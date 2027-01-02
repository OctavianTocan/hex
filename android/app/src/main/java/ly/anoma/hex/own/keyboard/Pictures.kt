package ly.anoma.hex.own

import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.webkit.MimeTypeMap
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.ClipboardRules
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.useInter
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** A picture made in the last minutes, which the top bar offers to put into the field. */
internal class Picture(val uri: Uri, val type: String, val at: Long, val screenshot: Boolean, val small: Bitmap)

/** The newest screenshot or copied picture, for two minutes and until it is used or typed past. Screenshots are looked for only
 * with the phone's permission for pictures, which Hex asks for once when it is opened; a copied picture needs none. Nothing is
 * looked at while the keyboard is away, and nothing but the picture that is tapped is ever read whole. */
internal class Pictures(private val ime: HexKeyboard, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Hex pictures").apply { isDaemon = true } }
    private val clipboard by lazy { ime.getSystemService(ClipboardManager::class.java) }
    private var watching = false
    private var newest: Picture? = null
    /** Pictures up to this moment are used, or were typed past. */
    private var past = 0L
    private val expire = Runnable { changed() }
    private val copied = ClipboardManager.OnPrimaryClipChangedListener { look() }
    private val made = object : ContentObserver(main) {
        override fun onChange(self: Boolean) { main.removeCallbacks(again); main.postDelayed(again, SETTLE_MS) }
    }
    private val again = Runnable { look() }

    fun watch(on: Boolean) {
        if (on == watching) return
        watching = on
        if (on) {
            clipboard?.addPrimaryClipChangedListener(copied)
            if (allowed(ime)) ime.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, made)
            look()
        } else {
            clipboard?.removePrimaryClipChangedListener(copied)
            ime.contentResolver.unregisterContentObserver(made)
            main.removeCallbacks(again); main.removeCallbacks(expire)
        }
    }

    private val forget = Runnable { recent() }
    fun close() { watch(false); main.removeCallbacks(forget); worker.shutdownNow() }

    /** What to offer in the field that is open now, if it takes pictures. */
    fun forNames() = newest?.takeIf { fresh(it.at) }
    fun offer(): Picture? = newest?.takeIf { it.at > past && System.currentTimeMillis() - it.at in 0 until FRESH_MS && takes(it.type) }

    /** It was used, or something was typed instead. */
    fun done() { if (newest != null) { past = System.currentTimeMillis(); newest = null; changed() } }

    private fun takes(type: String) = ime.currentInputEditorInfo?.contentMimeTypes?.any { ClipDescription.compareMimeTypes(type, it) } == true

    private fun look() {
        if (!watching) return
        // The clipboard answers only to the keyboard that is open, so it is asked here and not on the worker.
        val clip = clipboard?.primaryClipDescription?.takeIf {
            it.hasMimeType("image/*") && fresh(it.timestamp) && it.extras?.getBoolean(ClipboardRules.SENSITIVE) != true
        }
        val clipUri = if (clip == null) null else runCatching { clipboard?.primaryClip?.getItemAt(0)?.uri }.getOrNull()
        val screens = allowed(ime)
        val remember = ime.feedback.clipboardHistory && !PrivateTyping.on(ime) && ime.engine.learnsTyping && !ime.engine.secure
        if (!remember && clip != null) excludeThrough(clip.timestamp)
        // A copied picture can only be read while it is the last thing copied.
        newest?.takeIf { !it.screenshot && clip == null && (clipboard?.primaryClipDescription?.timestamp ?: 0) > it.at }?.let { newest = null; changed() }
        if (clipUri == null && !screens) return
        if (worker.isShutdown) return
        worker.execute {
            val copied = clipUri?.let { uri -> runCatching { picture(uri, clip!!.timestamp, screenshot = false) }.getOrNull() }
            if (copied != null && remember && !PrivateTyping.on(ime) && ime.feedback.clipboardHistory)
                runCatching { keep(copied) }
            val found = listOfNotNull(if (screens) runCatching { screenshot() }.getOrNull() else null, copied).maxByOrNull { it.at }
            if (found != null) main.post {
                if (!watching || found.at <= past || found.uri == newest?.uri) return@post
                newest = found
                main.removeCallbacks(expire)
                main.postDelayed(expire, (found.at + FRESH_MS - System.currentTimeMillis()).coerceAtLeast(0) + 1)
                changed()
            }
        }
    }

    private fun fresh(at: Long) = at > past && System.currentTimeMillis() - at in 0 until FRESH_MS

    private fun screenshot(): Picture? {
        val media = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val since = (System.currentTimeMillis() - FRESH_MS) / 1000
        return ime.contentResolver.query(media, arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED),
            "${MediaStore.Images.Media.DATE_ADDED} > ? AND ${MediaStore.Images.Media.IS_PENDING} = 0 AND " +
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?", arrayOf("$since", "%Screenshots%"),
            "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use {
            if (!it.moveToFirst()) return null
            // The gallery counts in whole seconds: the end of its second, so that a picture is never older than what was used before it.
            val at = minOf(it.getLong(1) * 1000 + 999, System.currentTimeMillis())
            if (!fresh(at)) null else picture(ContentUris.withAppendedId(media, it.getLong(0)), at, screenshot = true)
        }
    }

    private fun picture(uri: Uri, at: Long, screenshot: Boolean): Picture {
        val small = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ime.contentResolver, uri)) { decoder, info, _ ->
            decoder.setTargetSampleSize((minOf(info.size.width, info.size.height) / SMALL).coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return Picture(uri, ime.contentResolver.getType(uri) ?: "image/png", at, screenshot, small)
    }

    /** Only when it is needed: the keyboard makes this object before Android has given it any folder to ask for. */
    private val copies by lazy { File(ime.cacheDir, COPIES) }
    /** Copies [picture], as what was copied can only be read while it is the last thing copied. */
    private fun keep(picture: Picture) {
        if (picture.at <= cleared || kept.any { it.at == picture.at }) return
        copies.mkdirs()
        val file = File(copies, "${picture.at}")
        ime.contentResolver.openInputStream(picture.uri)!!.use { from -> file.outputStream().use { from.copyTo(it) } }
        synchronized(kept) {
            if (picture.at <= cleared || !ime.feedback.clipboardHistory || PrivateTyping.on(ime)) {
                file.delete()
                return
            }
            kept.add(0, Picture(Uri.fromFile(file), picture.type, picture.at, false, picture.small))
            while (kept.size > MOST) kept.removeAt(kept.size - 1)
        }
        tidy()
        main.removeCallbacks(forget); main.postDelayed(forget, KEEP_MS + 1000)
    }
    /** No copy stays on the phone longer than it is offered. */
    private fun tidy() { copies.listFiles()?.filter { old -> kept.none { "${it.at}" == old.name } }?.forEach(File::delete) }
    /** Those the open field takes. */
    fun recent(): List<Picture> {
        if ((kept.removeIf { System.currentTimeMillis() - it.at > KEEP_MS } || kept.isEmpty()) && !worker.isShutdown) worker.execute { tidy() }
        return if (!ime.feedback.clipboardHistory || ime.engine.secure) emptyList() else kept.filter { takes(it.type) }
    }

    /** Gives the field a copy of [picture], which only the app with that field may read. */
    fun paste(picture: Picture) {
        val field = ime.currentInputEditorInfo ?: return
        val owner = ime.editorSession
        if (!ime.acceptsPaste(owner) || !takes(picture.type)) return
        done()
        worker.execute {
            val shared = runCatching {
                val folder = File(ime.cacheDir, FOLDER).apply { mkdirs() }
                folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > KEEP_MS }?.forEach(File::delete)
                val end = MimeTypeMap.getSingleton().getExtensionFromMimeType(picture.type) ?: "png"
                val copy = File(folder, "${System.currentTimeMillis()}.$end")
                ime.contentResolver.openInputStream(picture.uri)!!.use { from -> copy.outputStream().use { from.copyTo(it) } }
                FileProvider.getUriForFile(ime, "${ime.packageName}.words", copy)
            }.getOrNull() ?: return@execute
            main.post {
                val now = ime.currentInputEditorInfo
                if (!ime.acceptsPaste(owner) || !takes(picture.type) ||
                    now?.packageName != field.packageName || now?.fieldId != field.fieldId) return@post
                ime.engine.unmark()
                ime.currentInputConnection?.commitContent(
                    InputContentInfo(shared, ClipDescription(ime.getString(R.string.own_picture), arrayOf(picture.type))),
                    InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
            }
        }
    }

    companion object {
        private val kept = java.util.concurrent.CopyOnWriteArrayList<Picture>()
        @Volatile private var cleared = 0L
        fun excludeThrough(time: Long) = synchronized(kept) { cleared = maxOf(cleared, time) }
        fun historyCount() = kept.size
        fun clearHistory(context: Context) {
            val until = System.currentTimeMillis()
            synchronized(kept) {
                cleared = until
                kept.clear()
            }
            // Only our local history copies, never the source or a file shared with an editor.
            val folder = File(context.cacheDir, COPIES)
            Thread({
                folder.listFiles()?.filter { (it.name.toLongOrNull() ?: 0L) <= until }?.forEach(File::delete)
            }, "Clear picture history").start()
        }
        private const val FRESH_MS = 2 * 60 * 1000L
        private const val KEEP_MS = 60 * 60 * 1000L
        /** The phone writes a screenshot in several steps. */
        private const val SETTLE_MS = 250L
        private const val SMALL = 96
        private const val FOLDER = "pictures"
        private const val COPIES = "copied"
        private const val MOST = 6
        val PERMISSION = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        /** Android 14 lets one choose single pictures: a new screenshot is never among them. */
        fun partly(context: Context) = Build.VERSION.SDK_INT >= 34 && !allowed(context) &&
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        fun allowed(context: Context) = context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
    }
}

/** The picture on offer in the middle of the top bar, as Gboard's: small and round, with what it is beside it. */
internal class PictureChip(context: Context, private val use: (Picture) -> Unit) : FrameLayout(context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private var shown: Picture? = null
    private val image = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
        }
        clipToOutline = true
    }
    private val title = TextView(context).apply {
        useInter(500); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); setTextColor(context.hexColor(R.color.ink))
        includeFontPadding = false; maxLines = 1
    }
    private val pill = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val spacing = ConcentricPill.labeled(dp(34), dp(26), dp(10))
        setPaddingRelative(spacing.leading, 0, spacing.trailing, 0)
        val shape = GradientDrawable().apply { cornerRadius = dp(34)/2f; setColor(context.hexColor(R.color.key)) }
        background = RippleDrawable(ColorStateList.valueOf(context.hexColor(R.color.pressed)), shape, null)
        addView(image, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(10) })
        addView(title)
        isFocusable = true
        setOnClickListener { shown?.let(use) }
    }
    init { addView(pill, LayoutParams(LayoutParams.WRAP_CONTENT, dp(34), Gravity.CENTER)) }

    fun show(picture: Picture?) {
        if (picture != null && picture !== shown) {
            image.setImageBitmap(picture.small)
            title.setText(if (picture.screenshot) R.string.own_screenshot else R.string.own_picture)
            pill.contentDescription = context.getString(R.string.own_picture_paste, title.text)
        }
        shown = picture
        appear(picture != null)
    }
}
