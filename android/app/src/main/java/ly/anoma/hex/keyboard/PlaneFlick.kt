package ly.anoma.hex.keyboard

import android.view.MotionEvent
import ly.anoma.hex.R
import android.widget.ImageView
import ly.anoma.hex.own.ThumbFit

/** A center tap or directional flick selects one character on release. */
internal fun KeyPlaneView.flickRow(row: KeyRowLayout, index: Int, profile: ThumbFit, swapped: Boolean) {
    val kana = profile.mode == 2
    val alphabet = if (kana) Kana.groups else listOf("abc","def","ghi","jkl","mno","pqrs","tuv","wxyz", ".,?!'", "-/@:_")
    val seams = listOf("abc","def","ghi","jkl","mno","pqrs","tuv","wxyz","","","", "")
    val edges = profile.flickEdges(seams.subList(index*4,index*4+4))
    for (i in 0..3) {
        val at = index*4+i
        val key = when (at) {
            (if (swapped) 8 else 11) -> deletePress.newDeleteKey().also { deleteKey = it }
            (if (swapped) 11 else 8) -> if (kana) conversionKey() else
                caps.icon(shiftIconFor(requireNotNull(current)),shiftDescription(requireNotNull(current)),modifier,
                    { ime.engine.shiftDown(); ime.engine.shiftUp() }).also { shiftIcon = it.face.getChildAt(0) as ImageView }
            else -> {
                val group = alphabet[if (at < 8) at else at-1]
                val face = if (kana) group.take(1) else if (at == 10) "↶  -  →" else group
                val label = if (current?.shifted == true) face.uppercase() else face
                val k = caps.cap(label,label,caps.key,if (kana) 19f else 17f) { ime.engine.flickLetter(cased(group.first()),kana) }
                groups.add(k to face)
                if (profile.hidden) k.label?.alpha = 0f
                flickTouch(k, {
                    val chars = group.map { cased(it) }
                    if (!kana && at == 10) listOf("-","↶","/","→","_")
                    else if (kana) chars else chars + List(5-chars.size) { d ->
                        if (chars.size+d == 4) (at+1).toString() else chars.last()
                    }
                }) { options, direction ->
                    when (val choice = options[direction]) {
                        "↶" -> ime.engine.undoFlick()
                        "→" -> ime.engine.advanceFlick()
                        else -> ime.engine.flickLetter(choice,kana)
                    }
                }
                k
            }
        }
        row.add(key,edges[i],edges[i+1]-edges[i])
    }
}

internal fun KeyPlaneView.conversionKey(): KeyCap {
    val explicitKana=current?.letterLayout=="ja"
    if (literalABC) return caps.cap(if(explicitKana)"ABC" else "変",context.getString(R.string.keyboard_kana_return),modifier,17f,::toggleLiteralInput)
    val k = caps.cap("変",context.getString(if(explicitKana)R.string.keyboard_basic_kana_convert else R.string.keyboard_kana_convert),modifier,17f) {
        val choices = ime.engine.kanaChoices()
        if (choices.isEmpty()) toggleLiteralInput() else ime.engine.convertKana(choices.first(),choices[3])
    }
    flickTouch(k, {
        val choices = ime.engine.kanaChoices()
        if (choices.isEmpty()) List(5) { "ABC" } else choices.take(4)+"ABC"
    }) { options, direction ->
        if (options[direction] == "ABC") toggleLiteralInput()
        else ime.engine.convertKana(options.first(),options[if (direction == 0) 3 else direction])
    }
    return k
}

private fun KeyPlaneView.flickTouch(key: KeyCap, choices: () -> List<String>, commit: (List<String>,Int)->Unit) {
    var id = -1
    var x = 0f
    var y = 0f
    var options = emptyList<String>()
    var last = -1
    key.setOnTouchListener { v,e ->
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            id = e.getPointerId(0); x = e.x; y = e.y; last = -1
            options = choices()
            v.isPressed = true
        }
        val index = e.findPointerIndex(id)
        if (e.actionMasked == MotionEvent.ACTION_CANCEL || index < 0 || !v.isPressed || e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            id = -1; v.isPressed = false; feedback.flick(key.face,null)
        } else {
            val dx = e.getX(index)-x; val dy = e.getY(index)-y
            val direction = when {
                maxOf(kotlin.math.abs(dx),kotlin.math.abs(dy)) < maxOf(slop,metrics.dp(12)) -> 0
                kotlin.math.abs(dx) > kotlin.math.abs(dy) -> if (dx < 0) 1 else 3
                dy < 0 -> 2
                else -> 4
            }
            if (direction != last && ime.previewAllowed) {
                val preview = if (options.last() == "ABC" && direction == 0) options[3] else options[direction]
                feedback.flick(key.face,preview.takeLast(8))
                last = direction
            }
            if ((e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_POINTER_UP) &&
                e.actionIndex == index) {
                id = -1; v.isPressed = false; feedback.clear()
                if (!ime.engine.secure && key.isAttachedToWindow) {
                    commit(options,direction)
                    key.typedOnLift()
                }
            }
        }
        true
    }
}
