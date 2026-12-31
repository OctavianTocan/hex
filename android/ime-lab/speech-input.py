"""Feed a public 16 kHz PCM sample to the disposable emulator's virtual microphone."""
import os
from contextlib import nullcontext
from pathlib import Path
import sys
import time
import wave

import grpc
from google.protobuf.empty_pb2 import Empty
import emulator_controller_pb2 as emulator
from emulator_controller_pb2_grpc import EmulatorControllerStub


def lab():
    serial = os.environ["ANDROID_SERIAL"]
    directory = (Path.home() / "Library/Caches/TemporaryItems/avd/running" if sys.platform == "darwin"
                 else Path("/run/user", str(os.getuid()), "avd/running"))
    for path in directory.glob("pid_*.ini"):
        config = dict(line.split("=", 1) for line in path.read_text().splitlines() if "=" in line)
        if config.get("avd.id", config.get("avd.name")) != "h4xLab29975082" or serial != "emulator-" + config.get("port.serial", ""):
            continue
        endpoint = "127.0.0.1:" + str(int(config["grpc.port"]))
        client = EmulatorControllerStub(grpc.insecure_channel(endpoint))
        auth = [("authorization", "Bearer " + config["grpc.token"])]
        if client.getMicrophoneState(Empty(), metadata=auth, timeout=4).realAudioEnabled:
            raise RuntimeError("Disable host microphone access on the disposable AVD first")
        return client, auth
    raise RuntimeError("Missing isolated h4x emulator")


def packets(path):
    fmt = emulator.AudioFormat(samplingRate=16000, channels=emulator.AudioFormat.Mono,
                               format=emulator.AudioFormat.AUD_FMT_S16, mode=emulator.AudioFormat.MODE_REAL_TIME)
    with (nullcontext(None) if path == "--silence" else wave.open(path)) as sample:
        if sample is not None and (sample.getnchannels(), sample.getsampwidth(), sample.getframerate()) != (1, 2, 16000):
            raise ValueError("Expected 16 kHz mono PCM16")
        start = time.monotonic()
        for index in range(160):
            block = bytes(640) if sample is None else sample.readframes(320)
            if len(block) != 640:
                raise ValueError("Provide at least 3.2 seconds of speech")
            yield emulator.AudioPacket(format=fmt, audio=block)
            time.sleep(max(0, start + .02 * (index + 1) - time.monotonic()))


client, auth = lab()
if len(sys.argv) == 2:
    client.injectAudio(packets(sys.argv[1]), metadata=auth, timeout=10)
