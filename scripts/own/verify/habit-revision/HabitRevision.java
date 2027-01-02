import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.lang.reflect.*;
import ly.anoma.hex.own.Habits;
import ly.anoma.hex.typing.TypingModel;

/** Host execution of the actual compiled Habits class, using the existing
 * private-file AtomicFile test adapter (not an Android framework proof). */
public final class HabitRevision {
 static Habits create(TypingModel model,File file)throws Exception{var c=Habits.class.getDeclaredConstructor(TypingModel.class,File.class);c.setAccessible(true);return c.newInstance(model,file);}
 static void load(Habits h)throws Exception{Method m=Habits.class.getDeclaredMethod("load");m.setAccessible(true);m.invoke(h);}
 static void require(boolean value,String what){if(!value)throw new IllegalStateException(what);}
 static void flush(Habits h){h.save();Habits.Companion.saveNow();}
 public static void main(String[] args)throws Exception{
  Path out=Paths.get(args[1]);require(!Files.exists(out),"fresh fixture only");Files.createDirectories(out);
  for(String language:List.of("en","es")){
   TypingModel model=TypingModel.Companion.file(Paths.get(args[0],"typing",language+".hextm").toFile(),language);
   String word=language.equals("en")?"hello":"hola";String other=language.equals("en")?"world":"mundo";
   require(model.index(word)>=0&&model.index(other)>=0,"fixture dictionary words");
   File file=out.resolve(language+".tsv").toFile();Files.writeString(file.toPath(),word+"\t2.0\n"+other+"\tNaN\ninvalid-record\n");
   Habits old=create(model,file);load(old);require(old.counts().getWords()==1,"malformed rows must not corrupt valid records");require(old.state().getRevision()==0,"legacy starts at zero");
   for(int i=0;i<27;i++)old.wrote(null,word,other);old.wrote(null,null,"zzsyntheticword");old.slipped("zzsyntheticword",word);flush(old);
   var state=old.state();require(state.getRevision()==29&&state.getPersisted()==29&&state.getDirty()==0,"verified durable revision");
   var lines=Files.readAllLines(file.toPath());require(lines.getFirst().equals("# h4x-habits-v1 revision=29"),"compatible private revision header");require(lines.stream().anyMatch(x->x.startsWith("!\tzzsyntheticword\t")),"existing manual correction preserved");
   Habits restarted=create(model,file);load(restarted);require(restarted.state().getRevision()==29&&restarted.state().getPersisted()==29&&restarted.state().getDirty()==0,"actual restart revision");require(restarted.counts().equals(old.counts()),"language counts retained");require(restarted.meant("zzsyntheticword")!=null,"manual correction reload");
   restarted.wrote(null,null,word);flush(restarted);require(restarted.state().getRevision()==30&&restarted.state().getPersisted()==30,"next revision");
   File absent=out.resolve("missing-"+language).resolve("retry.tsv").toFile();Habits failed=create(model,absent);failed.wrote(null,null,word);flush(failed);require(failed.state().getRevision()==1&&failed.state().getPersisted()==0&&failed.state().getDirty()==1,"failed write remains dirty");
   Files.createDirectory(absent.toPath().getParent());flush(failed);require(failed.state().getPersisted()==1&&failed.state().getDirty()==0,"retry durable");
   Habits newRead=create(model,absent);load(newRead);require(newRead.state().getRevision()==1&&newRead.counts().getWords()==1,"retry reload");
   System.out.println(language+": legacy+malformed parse, exact verified revision 29, restart, revision 30, failure dirty and retry revision1; actual counts preserved");
  }
 }
}
