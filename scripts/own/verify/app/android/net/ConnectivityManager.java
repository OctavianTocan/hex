package android.net;

/** A network that charges for what is downloaded, so that every download waits until the check brings it. */
public class ConnectivityManager {
    public static class NetworkCallback { public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {} }
    public Network getActiveNetwork() { return new Network(); }
    public NetworkCapabilities getNetworkCapabilities(Network network) { return new NetworkCapabilities(); }
    public void registerDefaultNetworkCallback(NetworkCallback callback) {}
}
