package ly.anoma.hex.verify

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import ly.anoma.hex.own.SettingsSchema
import ly.anoma.hex.own.Takes
import ly.anoma.hex.own.PressPreset

/** An independent enumeration of the classes compiled into the current Android artifact, using a fresh synthetic phone. */
internal object SchemaInventory {
 @JvmStatic fun main(args:Array<String>){
  val phone=Phone(File(args[0]));val rows=JSONArray()
  for(s in SettingsSchema.all(phone)){
   val v=JSONObject().put("path",s.path).put("kind",when(s.takes){Takes.Flag->"flag";is Takes.Number->"number";is Takes.Choice->"choice";is Takes.Order->"order";is Takes.Own->"own"})
    .put("usual",if(s.takes is Takes.Own)JSONObject.NULL else s.takes.shown(s.current(phone)))
    .put("dynamic",s.now!=null).put("says",s.takes.says)
   when(val t=s.takes){is Takes.Choice->v.put("choices",JSONArray(t.values.keys.toList())).put("manual",JSONArray(t.byHand.values.toList()))
    is Takes.Order->v.put("choices",JSONArray(t.names.keys.toList()))
    is Takes.Number->v.put("range",JSONArray(listOf(t.range.first,t.range.last))).put("unit",t.unit)
    else->Unit}
   rows.put(v)
  }
  val moved=JSONObject();for((old,new) in SettingsSchema.moved)moved.put(old,new)
  val manual=JSONArray();for((what,why) in SettingsSchema.byHand)manual.put(JSONArray(listOf(what,why)))
  println(JSONObject().put("settings",rows).put("presets",JSONArray(PressPreset.entries.map{it.id}))
      .put("retired",moved).put("manual",manual).toString())
 }
}
