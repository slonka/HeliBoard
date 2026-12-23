// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.R
import helium314.keyboard.latin.database.ClipboardDao
import java.io.File
import kotlin.math.abs

/**
 * Floating clipboard history shown from the edge handle.
 *
 * It reads the keyboard's clipboard store, so it lists both keyboard copies and screen captures.
 * Tapping an entry copies it again and closes the panel.
 */
@SuppressLint("ViewConstructor")
class HistoryPanel(
    context: Context,
    private val onCapture: () -> Unit,
    private val onClose: () -> Unit
) : FrameLayout(context) {

    private val adapter = PanelAdapter(onCopy = { copyAgain(it) })
    private val empty: TextView
    private val density = resources.displayMetrics.density

    private var downX = 0f
    private var downY = 0f

    init {
        setBackgroundColor(0x99000000.toInt())
        setOnClickListener { onClose() }

        val dao = ClipboardDao.getInstance(context)
        val sheet = LayoutInflater.from(context).inflate(R.layout.screen_clip_panel, this, false)
        sheet.background = GradientDrawable().apply {
            setColor(0xF21C1C1E.toInt())
            cornerRadii = floatArrayOf(
                dpf(24f), dpf(24f), 0f, 0f, 0f, 0f, dpf(24f), dpf(24f)
            )
        }
        addView(
            sheet,
            LayoutParams(
                (resources.displayMetrics.widthPixels * CapturePrefs.panelWidthFraction(context)).toInt(),
                LayoutParams.MATCH_PARENT,
                Gravity.END
            )
        )

        empty = findViewById(R.id.screen_clip_empty)
        findViewById<View>(R.id.screen_clip_capture).setOnClickListener { onCapture() }
        findViewById<View>(R.id.screen_clip_close).setOnClickListener { onClose() }

        findViewById<RecyclerView>(R.id.screen_clip_list).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@HistoryPanel.adapter
        }

        val search = findViewById<EditText>(R.id.screen_clip_search)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = show(dao, s?.toString().orEmpty())
        })

        show(dao, "")
    }

    /** A swipe to the right closes the panel, wherever on the sheet it starts. */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (dx > 56f * density && dx > 2 * abs(dy)) {
                    onClose()
                    return true
                }
            }
        }
        return super.onInterceptTouchEvent(event)
    }

    private fun show(dao: ClipboardDao?, term: String) {
        val entries = dao?.getAll()?.filter { matches(it, term) }.orEmpty()
        adapter.submit(entries)
        empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun matches(entry: ClipboardHistoryEntry, term: String): Boolean {
        if (term.isBlank()) return true
        return entry.text?.contains(term, ignoreCase = true) == true ||
            entry.mimeTypes?.any { it.contains(term, ignoreCase = true) } == true
    }

    private fun copyAgain(entry: ClipboardHistoryEntry) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val ok = if (entry.filename != null) {
            val uri = entry.getContentUri(context)
            if (uri == null) false
            else runCatching { clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, entry.text ?: "Screen clip", uri)) }.isSuccess
        } else {
            val text = entry.text ?: return
            runCatching { clipboard.setPrimaryClip(ClipData.newPlainText("Screen clip", text)) }.isSuccess
        }
        Toast.makeText(
            context,
            if (ok) R.string.screen_clip_panel_copied else R.string.screen_clip_copy_failed,
            Toast.LENGTH_SHORT
        ).show()
        onClose()
    }

    private inner class PanelAdapter(
        private val onCopy: (ClipboardHistoryEntry) -> Unit
    ) : RecyclerView.Adapter<PanelAdapter.Holder>() {

        private val items = mutableListOf<ClipboardHistoryEntry>()

        fun submit(entries: List<ClipboardHistoryEntry>) {
            items.clear()
            items.addAll(entries)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.screen_clip_panel_item, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position], onCopy)
        }

        override fun getItemCount() = items.size

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            private val thumb: ImageView = view.findViewById(R.id.screen_clip_thumb)
            private val preview: TextView = view.findViewById(R.id.screen_clip_preview)
            private val copy: TextView = view.findViewById(R.id.screen_clip_copy)

            fun bind(entry: ClipboardHistoryEntry, onCopy: (ClipboardHistoryEntry) -> Unit) {
                if (entry.filename != null) {
                    val file = File(ClipboardDao.clipFilesDir, entry.filename)
                    thumb.visibility = View.VISIBLE
                    preview.visibility = View.GONE
                    thumb.setImageBitmap(Thumbs.decode(file, 512))
                } else {
                    thumb.setImageBitmap(null)
                    thumb.visibility = View.GONE
                    preview.visibility = View.VISIBLE
                    preview.text = entry.text
                }
                copy.setOnClickListener { onCopy(entry) }
            }
        }
    }

    private fun dpf(value: Float): Float = value * density
}
