"""Shared exact native groups for the package stage and package-set gate."""
import hashlib,subprocess
GROUPS={
 'speech_core':('libhexspeech.so','libears.so','libearsbase.so','libhexears.so','libhexearsbase.so'),
 'speech_extra':('libhexenglish.so',),'freya':('libhexfreya.so',),
 'voice':('libhexvoice.so',),'local_language':('libhexwords.so',),'annotation':('libhexannotate.so',),
}
BASE='libandroidx.graphics.path.so'
def sha(file):
 h=hashlib.sha256()
 with file.open('rb') as f:
  while block:=f.read(262144):h.update(block)
 return h.hexdigest()
def output(cmd):return subprocess.check_output([str(x) for x in cmd],text=True)
