package com.keyboarizx

import android.inputmethodservice.InputMethodService
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import java.util.Locale
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class KeyboarizImeService : InputMethodService() {
    // 0 = lowercase, 1 = one-shot shift, 2 = caps lock
    private var shiftState = 0
    private var lastSelectionForCase: String? = null
    private var selectionCaseMode = 0
    private var numberMode = false
    private var symbolPage = 1
    private var clipboardMode = false
    private var rizboardMode = false
    private var customMode = false
    private var clipboardPage = 0 // 0 = riwayat, 1 = sematan
    private var selectedPinCategory: String? = null
    private var pendingPinItem: String? = null
    private var pendingMoveFromCategory: String? = null
    private val prefs by lazy { getSharedPreferences("keyboard_settings", Context.MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    // Satu titik waktu untuk semua overlay agar animasi tidak reset saat halaman keyboard dibuat ulang.
    private val animationStartedAt = android.os.SystemClock.uptimeMillis()
    private val clipboardManager by lazy {
        getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }
    private var deleting = false
    private var enterButton: Button? = null
    private var rizboardEnterButton: Button? = null
    private var lastRizboardInsertedText: String? = null

    // Rekam salinan selama layanan IME masih hidup, termasuk saat tampilan keyboard tertutup.
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClipboard()
    }

    private val deleteRepeat = object : Runnable {
        override fun run() {
            if (!deleting) return
            deleteOne()
            handler.postDelayed(this, 55L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        clipboardManager.addPrimaryClipChangedListener(clipboardListener)
    }

    override fun onCreateInputView(): View = createKeyboardView()

    private fun createKeyboardView(): View {
        val selectedTheme = prefs.getString("selected_keyboard_theme", "Default")
        val rizTema2 = selectedTheme == "Riz Tema 2"
        val rizTema3 = selectedTheme == "Riz Tema 3"
        val rizTema4 = selectedTheme == "Riz Tema 4 – Furry Plush"
        val textColor = when {
            rizTema2 -> Color.parseColor("#252525")
            rizTema3 -> Color.parseColor("#FFE08A")
            rizTema4 -> Color.parseColor("#5A4650")
            else -> prefs.getInt("textColor", Color.parseColor("#F1C40F"))
        }
        val keyColor = when {
            rizTema2 -> Color.parseColor("#D8D6CF")
            rizTema3 -> Color.TRANSPARENT
            rizTema4 -> Color.WHITE
            else -> prefs.getInt("keyColor", Color.BLACK)
        }
        val backgroundColor = when {
            rizTema2 -> Color.parseColor("#050505")
            rizTema3 -> Color.parseColor("#21152F")
            rizTema4 -> Color.parseColor("#EAF4FC")
            else -> prefs.getInt("backgroundColor", Color.BLACK)
        }
        val keyShape = "PLUSH"

        // Palet warna dan garis khusus masing-masing tema.
        val shortcutBorder = when {
            rizTema2 -> Color.parseColor("#E85D75")
            rizTema3 -> Color.parseColor("#FF6FAE")
            rizTema4 -> Color.parseColor("#B8DDF4")
            else -> prefs.getInt("shortcutBorderColor", Color.parseColor("#39C6E8"))
        }
        val characterBorder = when {
            rizTema2 -> Color.parseColor("#42BCEB")
            rizTema3 -> Color.parseColor("#63E6BE")
            rizTema4 -> Color.parseColor("#9BCBEA")
            else -> prefs.getInt("characterBorderColor", Color.parseColor("#45B8E8"))
        }
        val functionBorder = when {
            rizTema2 -> Color.parseColor("#A78BFA")
            rizTema3 -> Color.parseColor("#FFC857")
            rizTema4 -> Color.parseColor("#F2A6C8")
            else -> prefs.getInt("functionBorderColor", Color.parseColor("#5BCD97"))
        }
        val boatPalette = listOf(
            Color.parseColor("#FF6FAE"), Color.parseColor("#63E6BE"),
            Color.parseColor("#FFC857"), Color.parseColor("#8CA8FF"),
            Color.parseColor("#D69CFF"), Color.parseColor("#FF9478")
        )

        // Aksen dibuat dari warna tombol + warna tulisan agar selalu selaras dengan tema aktif.
        val accentColor = blendThemeColors(keyColor, textColor, 0.28f)
        val accentTextColor = if (Color.luminance(accentColor) > 0.52f) {
            Color.rgb(20, 24, 30)
        } else {
            Color.WHITE
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
            setBackgroundColor(backgroundColor)
        }

        val toolRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        fun makeToolButton(label: String, weight: Float, borderColor: Int = Color.rgb(90, 112, 130), onClick: () -> Unit): Button {
            val button = Button(this).apply {
                text = label
                textSize = 13f
                val mainTab = label.contains("CLIPBOARD", true) || label == "RIZBOARD" || label == "CUSTOM"
                val tabColor = when {
                    label.contains("CLIPBOARD", true) -> boatPalette[0]
                    label == "RIZBOARD" -> boatPalette[1]
                    label == "CUSTOM" -> boatPalette[2]
                    label == "1+2" -> boatPalette[3]
                    else -> borderColor
                }
                val toolFill = when {
                    rizTema3 -> Color.TRANSPARENT
                    rizTema2 && mainTab -> Color.BLACK
                    rizTema2 -> Color.rgb(43, 45, 51)
                    else -> keyColor
                }
                setTextColor(if (rizTema3) tabColor else if (rizTema2) borderColor else textColor)
                background = KeyShapeDrawable(
                    toolFill, keyShape, resources.displayMetrics.density,
                    borderColor = if (rizTema3) tabColor else borderColor,
                    outlineOnly = rizTema3,
                    boatLine = rizTema3 && (mainTab || label == "1+2"),
                    inverted = rizTema3 && (label == "RIZBOARD" || label == "1+2")
                )
                typeface = Typeface.DEFAULT_BOLD
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(2), 0, dp(2), 0)
                setOnClickListener { onClick() }
            }
            val params = LinearLayout.LayoutParams(0, dp(36), weight)
            params.setMargins(dp(2), dp(1), dp(2), dp(3))
            toolRow.addView(button, params)
            return button
        }

        if (rizboardMode || customMode) {
            makeToolButton("HAPUS", 1.1f, Color.rgb(230, 105, 105)) { deleteLastRizboardText() }
            makeToolButton("SPASI", 1.1f, functionBorder) {
                currentInputConnection?.commitText(" ", 1)
            }
            rizboardEnterButton = makeToolButton(enterKeyLabel(), 1.25f, functionBorder) {
                performEnterAction()
            }
            makeToolButton("✕", 0.55f) {
                rizboardMode = false
                customMode = false
                setInputView(createKeyboardView())
            }
            root.addView(toolRow)

            val values = if (customMode) loadRizboardButtons() else listOf(
                "Brush212", "110188", "081094", "000", "11011988",
                "083819473139", "Brush1933", "==========================",
                ". can bisa login", ". kr aya otp", "@gmail.com", "1988"
            )
            val scroll = ScrollView(this)
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(2), 0, dp(2))
            }
            if (values.isEmpty()) {
                content.addView(TextView(this).apply {
                    text = "Belum ada tombol custom. Tambahkan melalui aplikasi KEYBOARIZ X."
                    textSize = 12f
                    setTextColor(textColor)
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(18), dp(12), dp(18))
                })
            } else {
                values.chunked(3).forEach { group ->
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    group.forEach { value ->
                        val key = Button(this).apply {
                            text = if (value.length > 16) value.take(15) + "…" else value
                            textSize = 13f
                            isAllCaps = false
                            minWidth = 0
                            minimumWidth = 0
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            setSingleLine(true)
                            setTextColor(textColor)
                            background = KeyShapeDrawable(
                                keyColor, keyShape, resources.displayMetrics.density,
                                borderColor = characterBorder
                            )
                            setPadding(dp(3), 0, dp(3), 0)
                            setOnClickListener {
                                currentInputConnection?.commitText(value, 1)
                                lastRizboardInsertedText = value
                            }
                        }
                        row.addView(key, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                            setMargins(dp(2), dp(2), dp(2), dp(2))
                        })
                    }
                    repeat(3 - group.size) {
                        row.addView(View(this), LinearLayout.LayoutParams(0, dp(46), 1f))
                    }
                    content.addView(row)
                }
            }
            scroll.addView(content)
            // Isi 208dp + toolbar 40dp + padding root 12dp = total 260dp.
            root.addView(scroll, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(208)
            ))
            attachCharacterOverlay(root)
            return root
        }

        if (clipboardMode) {
            makeToolButton("CLIPBOARD", 2.2f, shortcutBorder) { }
            makeToolButton("✕", 0.7f) {
                clipboardMode = false
                selectedPinCategory = null
                setInputView(createKeyboardView())
            }
            root.addView(toolRow)

            val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun addTab(label: String, page: Int) {
                val tab = Button(this).apply {
                    text = label
                    textSize = 12f
                    isAllCaps = false
                    minWidth = 0
                    minimumWidth = 0
                    setTextColor(if (rizTema2) shortcutBorder else if (clipboardPage == page) accentTextColor else textColor)
                    background = KeyShapeDrawable(
                        if (rizTema2) Color.BLACK else if (clipboardPage == page) accentColor else keyColor,
                        keyShape, resources.displayMetrics.density, borderColor = shortcutBorder
                    )
                    setOnClickListener {
                        clipboardPage = page
                        selectedPinCategory = null
                        setInputView(createKeyboardView())
                    }
                }
                val lp = LinearLayout.LayoutParams(0, dp(38), 1f)
                lp.setMargins(dp(2), dp(1), dp(2), dp(3))
                tabRow.addView(tab, lp)
            }
            addTab("RIWAYAT", 0)
            addTab("📌 SEMATAN", 1)
            root.addView(tabRow)

            val scrollView = ScrollView(this)
            val itemsLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(2), 0, dp(2))
            }

            fun addEmpty(message: String) {
                val emptyText = TextView(this).apply {
                    text = message
                    textSize = 14f
                    setTextColor(textColor)
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(24), dp(16), dp(24))
                }
                itemsLayout.addView(emptyText, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ))
            }

            fun addClipboardItem(item: String, pinnedItem: Boolean, category: String?) {
                val itemButton = Button(this).apply {                    text = (if (pinnedItem) "📌  " else "") +
                        if (item.length > 180) item.take(180) + "…" else item
                    textSize = 14f
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setTextColor(textColor)
                    background = KeyShapeDrawable(keyColor, keyShape, resources.displayMetrics.density, borderColor = shortcutBorder)
                    isAllCaps = false
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        currentInputConnection?.commitText(item, 1)
                        clipboardMode = false
                        selectedPinCategory = null
                        setInputView(createKeyboardView())
                    }
                    setOnLongClickListener {
                        val menu = PopupMenu(this@KeyboarizImeService, this)
                        if (!pinnedItem) {
                            menu.menu.add("Sematkan").setOnMenuItemClickListener {
                                pendingPinItem = item
                                pendingMoveFromCategory = null
                                selectedPinCategory = null
                                clipboardPage = 1
                                setInputView(createKeyboardView())
                                true
                            }
                            menu.menu.add("Hapus").setOnMenuItemClickListener {
                                val updated = loadClipboardHistory().toMutableList()
                                updated.remove(item)
                                saveClipboardHistory(updated)
                                setInputView(createKeyboardView())
                                true
                            }
                        } else {
                            menu.menu.add("Pindahkan kategori").setOnMenuItemClickListener {
                                pendingPinItem = item
                                pendingMoveFromCategory = category
                                selectedPinCategory = null
                                clipboardPage = 1
                                setInputView(createKeyboardView())
                                true
                            }
                            menu.menu.add("Lepas sematan").setOnMenuItemClickListener {
                                removePinnedItem(item)
                                setInputView(createKeyboardView())
                                true
                            }
                            menu.menu.add("Hapus").setOnMenuItemClickListener {
                                removePinnedItem(item)
                                val updated = loadClipboardHistory().toMutableList()
                                updated.remove(item)
                                saveClipboardHistory(updated)
                                setInputView(createKeyboardView())
                                true
                            }
                        }
                        menu.show()
                        true
                    }
                }
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.setMargins(dp(2), dp(2), dp(2), dp(2))
                itemsLayout.addView(itemButton, params)
            }

            if (clipboardPage == 0) {
                val history = loadClipboardHistory().filterNot { isPinned(it) }
                if (history.isEmpty()) {
                    addEmpty("Belum ada riwayat tersimpan.\nSalin teks untuk menambahkannya ke Clipboard.")
                } else {
                    history.forEach { addClipboardItem(it, false, null) }
                }
            } else {
                val categories = loadPinCategories()
                val category = selectedPinCategory
                val itemToPin = pendingPinItem
                if (itemToPin != null) {
                    addEmpty("PILIH KATEGORI")
                    categories.filterKeys { it != pendingMoveFromCategory }.forEach { (name, entries) ->
                        val choice = Button(this).apply {
                            text = "📁  $name  (${entries.size})"
                            textSize = 14f
                            gravity = Gravity.START or Gravity.CENTER_VERTICAL
                            setTextColor(textColor)
                            background = KeyShapeDrawable(keyColor, keyShape, resources.displayMetrics.density)
                            isAllCaps = false
                            setOnClickListener {
                                addPinnedItem(itemToPin, name)
                                pendingPinItem = null
                                pendingMoveFromCategory = null
                                selectedPinCategory = null
                                setInputView(createKeyboardView())
                            }
                        }
                        itemsLayout.addView(choice, LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
                    }
                    val cancel = Button(this).apply {
                        text = "BATAL"
                        setTextColor(textColor)
                        background = KeyShapeDrawable(keyColor, keyShape, resources.displayMetrics.density)
                        setOnClickListener {
                            pendingPinItem = null
                            pendingMoveFromCategory = null
                            setInputView(createKeyboardView())
                        }
                    }
                    itemsLayout.addView(cancel)
                    if (categories.keys.none { it != pendingMoveFromCategory }) {
                        addEmpty("Belum ada kategori tujuan. Buat kategori melalui aplikasi KEYBOARIZ X.")
                    }
                } else if (category == null) {
                    if (categories.isEmpty()) {
                        addEmpty("Belum ada teks yang disematkan.\\nSematkan teks dari halaman Riwayat.")
                    } else {
                        categories.forEach { (name, categoryItems) ->
                            val folderButton = Button(this).apply {
                                text = "📁  $name     (${categoryItems.size})"
                                textSize = 14f
                                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                                setTextColor(textColor)
                                background = KeyShapeDrawable(keyColor, keyShape, resources.displayMetrics.density)
                                isAllCaps = false
                                minWidth = 0
                                minimumWidth = 0
                                setPadding(dp(12), dp(8), dp(12), dp(8))
                                setOnClickListener {
                                    selectedPinCategory = name
                                    setInputView(createKeyboardView())
                                }
                                setOnLongClickListener {
                                    Toast.makeText(this@KeyboarizImeService,
                                        "Kelola kategori melalui aplikasi KEYBOARIZ X",
                                        Toast.LENGTH_SHORT).show()
                                    true
                                }
                            }
                            itemsLayout.addView(folderButton, LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
                        }
                    }
                    addEmpty("Buat dan atur kategori melalui aplikasi KEYBOARIZ X.\\nBuka aplikasi lalu pilih Kelola Kategori Sematan.")
                } else {
                    val back = Button(this).apply {
                        text = "‹  KATEGORI"
                        textSize = 13f
                        setTextColor(textColor)
                        background = KeyShapeDrawable(keyColor, keyShape, resources.displayMetrics.density)
                        isAllCaps = false
                        setOnClickListener {
                            selectedPinCategory = null
                            setInputView(createKeyboardView())
                        }
                    }
                    itemsLayout.addView(back, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(40)
                    ))
                    val entries = categories[category].orEmpty()
                    if (entries.isEmpty()) addEmpty("Kategori ini masih kosong.")
                    else entries.forEach { addClipboardItem(it, true, category) }
                }
            }

            scrollView.addView(itemsLayout)
            // Tinggi daftar dibuat tetap agar ScrollView tidak mengisi seluruh tinggi layar IME.
            // 166dp + toolbar 40dp + tab 42dp + padding root 12dp = total 260dp.
            root.addView(scrollView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(166)
            ))
            attachCharacterOverlay(root)
            return root
        }

        // Number Pad halaman 3 tidak menampilkan shortcut Clipboard, RIZBOARD, dan CUSTOM.
        if (!(numberMode && symbolPage == 3)) {
            makeToolButton("▤ Clipboard", 1f, shortcutBorder) {
                captureCurrentClipboard()
                clipboardMode = true
                rizboardMode = false
                setInputView(createKeyboardView())
            }
            makeToolButton("RIZBOARD", 1f, shortcutBorder) {
                clipboardMode = false
                rizboardMode = true
                customMode = false
                setInputView(createKeyboardView())            }
            makeToolButton("CUSTOM", 1f, shortcutBorder) {
                clipboardMode = false
                rizboardMode = false
                customMode = true
                setInputView(createKeyboardView())
            }
            makeToolButton("1+2", 1f, shortcutBorder) {
                clipboardMode = false
                rizboardMode = false
                customMode = false
                numberMode = true
                symbolPage = 3
                setInputView(createKeyboardView())
            }
            root.addView(toolRow)
        }

        var keyboardRowIndex = 0
        fun addRow(keys: List<String>, weights: List<Float> = List(keys.size) { 1f }) {
            val staggeredRow = false
            val invertedLoveRow = false
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                if (staggeredRow) setPadding(dp(12), 0, 0, 0)
            }
            keyboardRowIndex++
            keys.forEachIndexed { index, label ->
                val displayLabel = if (label == "↵") enterKeyLabel() else label
                val borderColor = if (rizTema3) {
                    boatPalette[(keyboardRowIndex + index + if (label in listOf("SPACE", "↵", "BARIS_BARU")) 2 else 0) % boatPalette.size]
                } else if (
                    label in listOf("SPACE", "SPACE_ICON", "⇧", "⌫", "↵", "BARIS_BARU", "?123", "ABC", "1+2", "=\\<")
                ) functionBorder else characterBorder
                val button = Button(this).apply {
                    text = when {
                        label == "⇧" && shiftState == 2 -> "⬆"
                        label == "⇧" -> "⇧"
                        label == "⌫" || label == "?123" -> label
                        label == "↵" -> displayLabel
                        label == "SPACE" && numberMode && symbolPage == 2 -> "⌨ KEYBOARIZ"
                        label == "SPACE_ICON" -> "␣"
                        label == "BARIS_BARU" -> "↵"
                        label == "SPACE" -> "SPACE"
                        else -> if (shiftState > 0 && !numberMode) label.uppercase() else label
                    }
                    textSize = when {
                        label == "SPACE" -> 10f
                        numberMode && symbolPage == 3 && label.length == 1 && label[0].isDigit() -> 26f
                        numberMode && symbolPage == 3 && label in listOf("+", "-", "*", "/", "%", "SPACE_ICON", "BARIS_BARU") -> 14f
                        numberMode && symbolPage == 3 -> 12f
                        else -> 18f
                    }
                    val isAccent = (label == "⇧" && shiftState > 0) || label == "↵" || label == "BARIS_BARU"
                    val plushMode = keyShape == "PLUSH"
                    val plushFunction = label in listOf("⇧", "⌫", "↵", "?123", "ABC", "1+2", "=\\<")
                    val plushOrange = label in listOf("Q", "T", "O", "A", "H") || isAccent || label == "SPACE"
                    val rizFunction = label in listOf("SPACE", "SPACE_ICON", "⇧", "⌫", "↵", "BARIS_BARU", "?123", "ABC", "1+2", "=\\<", ",", ".", "⚙")
                    val plushFill = when {
                        rizTema3 -> Color.TRANSPARENT
                        rizTema4 && label in listOf("↵", "BARIS_BARU") -> Color.parseColor("#F7B8D2")
                        rizTema4 && rizFunction -> Color.parseColor("#BFE4F8")
                        rizTema4 -> Color.WHITE
                        rizTema2 && rizFunction -> Color.rgb(43, 45, 51)
                        rizTema2 -> keyColor
                        plushMode && plushFunction -> Color.rgb(38, 32, 34)
                        plushMode && plushOrange -> Color.rgb(222, 105, 35)
                        plushMode -> Color.rgb(246, 229, 207)
                        isAccent -> accentColor
                        else -> keyColor
                    }
                    val plushText = when {
                        rizTema3 -> borderColor
                        rizTema4 -> Color.parseColor("#5A4650")
                        rizTema2 && rizFunction -> functionBorder
                        rizTema2 -> textColor
                        plushMode && plushFunction -> Color.WHITE
                        plushMode -> Color.rgb(65, 34, 27)
                        isAccent -> accentTextColor
                        else -> textColor
                    }
                    setTextColor(plushText)
                    background = KeyShapeDrawable(
                        plushFill,
                        keyShape,
                        resources.displayMetrics.density,
                        inverted = if (rizTema3) label in listOf("↵", "BARIS_BARU", "1+2") else invertedLoveRow,
                        borderColor = if (rizTema2 || rizTema3) borderColor else if (plushMode) null else borderColor,
                        outlineOnly = rizTema3,
                        boatLine = rizTema3 && label in listOf("SPACE", "SPACE_ICON", "↵", "BARIS_BARU", "1+2"),
                        pawPrint = rizTema4 && label in listOf("↵", "BARIS_BARU"),
                        furryTexture = rizTema4,
                        furryPressed = rizTema4
                    )
                    typeface = Typeface.DEFAULT
                    isAllCaps = false
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(0, 0, 0, 0)
                    if (label == "↵") enterButton = this

                    if (label == "⌫") {
                        // Hapus satu karakter saat dilepas; jika ditahan, mulai hapus berulang.
                        var backspacePointerDown = false
                        var backspaceLongPressed = false
                        val startLongDelete = Runnable {
                            if (backspacePointerDown && !backspaceLongPressed) {
                                backspaceLongPressed = true
                                deleting = true
                                deleteOne()
                                handler.postDelayed(deleteRepeat, 55L)
                            }
                        }
                        setOnTouchListener { _, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    backspacePointerDown = true
                                    backspaceLongPressed = false
                                    handler.removeCallbacks(startLongDelete)
                                    handler.postDelayed(startLongDelete, 350L)
                                    true
                                }
                                MotionEvent.ACTION_UP -> {
                                    backspacePointerDown = false
                                    handler.removeCallbacks(startLongDelete)
                                    if (backspaceLongPressed) {
                                        stopDeleting()
                                    } else {
                                        deleteOne()
                                    }
                                    true
                                }
                                MotionEvent.ACTION_CANCEL -> {
                                    backspacePointerDown = false
                                    handler.removeCallbacks(startLongDelete)
                                    stopDeleting()
                                    true
                                }
                                else -> true
                            }
                        }
                    } else if (numberMode && symbolPage == 3 && label == "0") {
                        // Number Pad: ketuk untuk 0, tekan lama untuk 000.
                        var zeroPointerDown = false
                        var zeroLongPressed = false
                        val markLongZero = Runnable {
                            if (zeroPointerDown && !zeroLongPressed) {
                                zeroLongPressed = true
                                currentInputConnection?.commitText("000", 1)
                            }
                        }
                        setOnTouchListener { _, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    zeroPointerDown = true
                                    zeroLongPressed = false
                                    handler.removeCallbacks(markLongZero)
                                    handler.postDelayed(markLongZero, 350L)
                                    true
                                }
                                MotionEvent.ACTION_UP -> {
                                    zeroPointerDown = false
                                    handler.removeCallbacks(markLongZero)
                                    if (!zeroLongPressed) {
                                        currentInputConnection?.commitText("0", 1)
                                    }
                                    true
                                }
                                MotionEvent.ACTION_CANCEL -> {
                                    zeroPointerDown = false
                                    handler.removeCallbacks(markLongZero)
                                    true
                                }
                                else -> true
                            }
                        }
                    } else if (!numberMode && alternateCharacters.containsKey(label)) {
                        // Huruf beraksen: ketuk untuk huruf biasa, tahan untuk membuka pilihan.
                        var pointerDown = false
                        var alternatePopup: PopupWindow? = null
                        val showAlternates = Runnable {
                            if (pointerDown && alternatePopup == null) {
                                alternatePopup = showAlternateCharacters(this, label)
                                alternatePopup?.setOnDismissListener {
                                    alternatePopup = null
                                }
                            }
                        }
                        setOnTouchListener { _, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    pointerDown = true
                                    handler.removeCallbacks(showAlternates)
                                    handler.postDelayed(showAlternates, 350L)
                                    true
                                }
                                MotionEvent.ACTION_UP -> {
                                    pointerDown = false
                                    handler.removeCallbacks(showAlternates)
                                    if (alternatePopup == null) handleKey(label)
                                    true
                                }
                                MotionEvent.ACTION_CANCEL -> {
                                    pointerDown = false
                                    handler.removeCallbacks(showAlternates)
                                    true
                                }
                                MotionEvent.ACTION_MOVE -> true
                                else -> true
                            }
                        }
                    } else {
                        // Proses tombol pada ACTION_DOWN agar input tidak menunggu jari diangkat.
                        setOnTouchListener { _, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    if ((label == "1+2" || label == "1 2 3 4") && numberMode) {
                                        symbolPage = if (symbolPage == 3) 2 else 3
                                        setInputView(createKeyboardView())
                                    } else {
                                        handleKey(label)
                                    }
                                    true
                                }
                                MotionEvent.ACTION_MOVE,
                                MotionEvent.ACTION_UP,
                                MotionEvent.ACTION_CANCEL -> true
                                else -> true
                            }
                        }
                    }
                }
                val keyHeight = if (numberMode && symbolPage == 3) 58 else 48
                val params = LinearLayout.LayoutParams(0, dp(keyHeight), weights[index])
                // Hilangkan celah mati pada area sentuh: batas tombol saling berdempetan,
                // sementara inset drawable tetap menjaga jarak visual antar bentuk tombol.
                params.setMargins(0, dp(2), 0, dp(2))
                if (numberMode && symbolPage == 3 && label == "0") {
                    // Penanda kecil "000" di sudut tombol 0 sebagai petunjuk tekan lama.
                    val keyContainer = FrameLayout(this)
                    keyContainer.addView(button, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    ))
                    val indicator = TextView(this).apply {
                        text = "000"
                        textSize = 8f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(textColor)
                        gravity = Gravity.CENTER
                        isClickable = false
                        isFocusable = false
                        elevation = dp(8).toFloat()
                    }
                    keyContainer.addView(indicator, FrameLayout.LayoutParams(
                        dp(23), dp(13), Gravity.TOP or Gravity.END
                    ).apply {
                        topMargin = dp(3)
                        rightMargin = dp(4)
                    })
                    row.addView(keyContainer, params)
                } else if (!numberMode && alternateCharacters.containsKey(label)) {
                    // Titik kecil menandai tombol yang memiliki karakter alternatif saat ditekan lama.
                    val keyContainer = FrameLayout(this)
                    keyContainer.addView(button, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    ))
                    val indicator = View(this).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.rgb(125, 190, 220))
                        }
                        // Tombol Android memiliki elevation bawaan; naikkan titik agar tampil di atas tombol.
                        elevation = dp(8).toFloat()
                        isClickable = false
                        isFocusable = false
                    }
                    keyContainer.addView(indicator, FrameLayout.LayoutParams(
                        dp(4), dp(4), Gravity.TOP or Gravity.END
                    ).apply {
                        setMargins(0, dp(6), dp(6), 0)
                    })
                    row.addView(keyContainer, params)
                } else {
                    row.addView(button, params)
                }
            }
            root.addView(row)
        }

        if (numberMode) {
            if (symbolPage == 1) {
                // Halaman simbol 1: pertahankan susunan yang sudah cocok dengan Gboard.
                addRow(listOf("1","2","3","4","5","6","7","8","9","0"))
                addRow(listOf("@","#","$","_","&","-","+","(",")","/"))
                addRow(listOf("=\\<","*","\"","'",":",";","!","?","⌫"),
                    listOf(1.25f,1f,1f,1f,1f,1f,1f,1f,1.4f))
                addRow(listOf("ABC", ",", "⚙", "SPACE", ".", "↵"),
                    listOf(1.3f,0.7f,1.2f,2.8f,0.7f,1.3f))
            } else if (symbolPage == 2) {
                // Halaman simbol 2: jangan ubah, ini susunan Gboard yang sudah disetujui.
                addRow(listOf("~","\u0060","|","•","√","π","÷","×","§","Δ"))
                addRow(listOf("£","¢","€","¥","^","°","=","{","}","\\"))
                addRow(listOf("=\\<","%","©","®","™","✓","[","]","⌫"),
                    listOf(1.25f,1f,1f,1f,1f,1f,1f,1f,1.4f))
                addRow(listOf("ABC", ",", "⚙", "SPACE", ".", "↵"),
                    listOf(1.3f,0.7f,1.2f,2.8f,0.7f,1.3f))
            } else {
                // Halaman 3: Number Pad ala Gboard.
                // Tombol angka dibuat besar; operator dan tombol fungsi lebih kecil.
                // Angka 0 diposisikan tepat di bawah angka 8.
                addRow(listOf("+","1","2","3","%"), listOf(0.6f,1.2f,1.2f,1.2f,0.6f))
                addRow(listOf("-","4","5","6","SPACE_ICON"), listOf(0.6f,1.2f,1.2f,1.2f,0.6f))
                addRow(listOf("*","7","8","9","⌫"), listOf(0.6f,1.2f,1.2f,1.2f,0.6f))
                addRow(listOf("/","ABC",",","1+2","0","=",".","BARIS_BARU"),
                    listOf(0.45f,0.8f,0.45f,0.8f,1.2f,0.9f,0.45f,1.15f))
            }
        } else {
            addRow(listOf("q","w","e","r","t","y","u","i","o","p"))
            addRow(listOf("a","s","d","f","g","h","j","k","l"))
            addRow(listOf("⇧","z","x","c","v","b","n","m","⌫"),
                listOf(1.3f,1f,1f,1f,1f,1f,1f,1f,1.3f))
            addRow(listOf("?123", ",", "SPACE", ".", "↵"),
                listOf(1.4f,0.8f,3.8f,0.8f,1.4f))
        }
        // Semua animasi karakter tampil di setiap halaman dan mode keyboard.
        attachCharacterOverlay(root)
        return root
    }

    private fun currentAnimationRoute(): String =
        prefs.getString("keyboard_animation_route", "SNAKE") ?: "SNAKE"

    private fun attachCharacterOverlay(keyboard: ViewGroup) {
        when (prefs.getString("keyboard_character", "NONE")) {
            "ANT" -> withAntOverlay(keyboard)
            "DRAGONFLY" -> withDragonflyOverlay(keyboard)
            "EAGLE" -> withEagleOverlay(keyboard)
            "MUSTANG" -> withMustangOverlay(keyboard)
            "MOTORCYCLE" -> withMotorcycleOverlay(keyboard)
            "CHICKEN" -> withChickenOverlay(keyboard)
            "NONE" -> Unit
            else -> Unit
        }
    }

    private fun withDragonflyOverlay(keyboard: View) {
        val group = keyboard as? ViewGroup ?: return
        val view = DragonflyOverlayView(this, currentAnimationRoute(), animationStartedAt)
        group.overlay.add(view)
        fun fit() {
            val w = group.width; val h = group.height
            if (w <= 0 || h <= 0) return
            view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, w, h)
        }
        group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        group.post { fit() }
    }


    private fun withEagleOverlay(keyboard: View) {
        val group = keyboard as? ViewGroup ?: return
        val eagle = EagleOverlayView(this, currentAnimationRoute(), animationStartedAt)
        group.overlay.add(eagle)
        fun fit() {
            val w = group.width; val h = group.height
            if (w <= 0 || h <= 0) return
            eagle.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            eagle.layout(0, 0, w, h)
        }
        group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        group.post { fit() }
    }

    private fun withMustangOverlay(keyboard: View) {
        val group = keyboard as? ViewGroup ?: return
        val car = MustangOverlayView(this, currentAnimationRoute(), animationStartedAt)
        group.overlay.add(car)
        fun fit() {
            val w = group.width; val h = group.height
            if (w <= 0 || h <= 0) return
            car.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            car.layout(0, 0, w, h)
        }
        group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        group.post { fit() }
    }

    private fun withMotorcycleOverlay(keyboard: View) {
        val group = keyboard as? ViewGroup ?: return
        val bike = MotorcycleOverlayView(this, currentAnimationRoute(), animationStartedAt)
        group.overlay.add(bike)
        fun fit() {
            val w = group.width; val h = group.height
            if (w <= 0 || h <= 0) return
            bike.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            bike.layout(0, 0, w, h)
        }
        group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        group.post { fit() }
    }

    private fun withChickenOverlay(keyboard: View) {
        val group = keyboard as? ViewGroup ?: return
        val chicken = ChickenOverlayView(this, currentAnimationRoute(), animationStartedAt)
        group.overlay.add(chicken)
        fun fit() {
            val w = group.width; val h = group.height
            if (w <= 0 || h <= 0) return
            chicken.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            chicken.layout(0, 0, w, h)
        }
        group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        group.post { fit() }
    }

    private fun withAntOverlay(keyboard: View) {
        val group = keyboard as? ViewGroup ?: return
        val ant = AntOverlayView(this, currentAnimationRoute(), animationStartedAt)
        group.overlay.add(ant)

        fun fitOverlay() {
            val w = group.width
            val h = group.height
            if (w <= 0 || h <= 0) return
            ant.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            ant.layout(0, 0, w, h)
        }

        group.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitOverlay() }
        group.post { fitOverlay() }
    }

    private fun loadRizboardButtons(): List<String> {
        val raw = prefs.getString("rizboard_custom_buttons", null) ?: return emptyList()
        return try {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { i -> json.optString(i).takeIf { it.isNotEmpty() } }.distinct()
        } catch (_: Exception) { emptyList() }
    }

    private fun loadClipboardHistory(): List<String> {
        val raw = prefs.getString("clipboard_history", null) ?: return emptyList()
        return try {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { index ->
                json.optString(index).takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveClipboardHistory(items: List<String>) {
        val json = JSONArray()
        items.distinct().take(20).forEach { json.put(it) }
        prefs.edit().putString("clipboard_history", json.toString()).apply()
    }

    // Migrasi otomatis: sematan versi lama masuk ke kategori Belum Dikategorikan.
    private fun loadPinCategories(): LinkedHashMap<String, List<String>> {
        val raw = prefs.getString("clipboard_pin_categories", null)
        if (raw != null) {
            return try {
                val json = JSONObject(raw)
                val result = linkedMapOf<String, List<String>>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    val array = json.optJSONArray(name) ?: JSONArray()
                    val values = (0 until array.length()).mapNotNull { i ->
                        array.optString(i).takeIf { it.isNotBlank() }
                    }.distinct()
                    result[name] = values
                }
                result
            } catch (_: Exception) {
                linkedMapOf()
            }
        }
        val legacy = loadLegacyPinnedClipboard()
        val migrated = linkedMapOf<String, List<String>>()
        if (legacy.isNotEmpty()) migrated["Belum Dikategorikan"] = legacy
        savePinCategories(migrated)
        prefs.edit().remove("clipboard_pinned").apply()
        return migrated
    }

    private fun loadLegacyPinnedClipboard(): List<String> {
        val raw = prefs.getString("clipboard_pinned", null) ?: return emptyList()
        return try {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { i ->
                json.optString(i).takeIf { it.isNotBlank() }
            }.distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePinCategories(categories: Map<String, List<String>>) {
        val json = JSONObject()
        categories.forEach { (name, items) ->
            val array = JSONArray()
            items.distinct().forEach { array.put(it) }
            json.put(name, array)
        }
        prefs.edit().putString("clipboard_pin_categories", json.toString()).apply()
    }

    private fun allPinnedItems(): List<String> =
        loadPinCategories().values.flatten().distinct()

    private fun isPinned(item: String): Boolean = item in allPinnedItems()

    private fun addPinnedItem(item: String, category: String) {
        val categories = loadPinCategories()
        val updated = categories.mapValues { (_, values) -> values.filterNot { it == item } }.toMutableMap()
        updated[category] = (updated[category].orEmpty() + item).distinct()
        savePinCategories(updated)
        val history = loadClipboardHistory().toMutableList()
        history.remove(item)
        saveClipboardHistory(history)
    }

    private fun removePinnedItem(item: String) {
        val categories = loadPinCategories()
        val updated = categories.mapValues { (_, values) -> values.filterNot { it == item } }
        savePinCategories(updated)
        val history = loadClipboardHistory().toMutableList()
        history.remove(item)
        history.add(0, item)
        saveClipboardHistory(history)
    }

    private fun captureCurrentClipboard() {
        val clip = clipboardManager.primaryClip ?: return
        val description = clip.description
        if (description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN).not() &&
            description.hasMimeType("text/html").not()) return
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true) return

        val text = clip.getItemAt(0).coerceToText(this)?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return
        if (isPinned(text)) return
        val history = loadClipboardHistory().toMutableList()
        history.remove(text)
        history.add(0, text)
        saveClipboardHistory(history)
    }

    private fun enterKeyLabel(): String {
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
        return when (action) {
            EditorInfo.IME_ACTION_SEARCH -> "Cari"
            EditorInfo.IME_ACTION_GO -> "Go"
            EditorInfo.IME_ACTION_SEND -> "Kirim"
            // NEXT, DONE and ordinary Enter are all treated as newline.
            else -> "↵"
        }
    }

    private fun refreshEnterKey() {
        val label = enterKeyLabel()
        enterButton?.text = label
        rizboardEnterButton?.text = label
    }

    private fun performEnterAction() {
        val connection = currentInputConnection ?: return
        val action = currentInputEditorInfo?.imeOptions
            ?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_NONE

        // Samakan perilaku tombol Enter utama dan tombol Enter di RIZBOARD.
        when (action) {
            EditorInfo.IME_ACTION_SEARCH,
            EditorInfo.IME_ACTION_GO,
            EditorInfo.IME_ACTION_SEND -> connection.performEditorAction(action)
            else -> connection.commitText("\n", 1)
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        refreshEnterKey()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        refreshEnterKey()
        // Ambil salinan terbaru saat keyboard dibuka kembali.
        captureCurrentClipboard()
    }

    private val alternateCharacters = mapOf(
        "e" to listOf("é", "è", "ê", "ë", "ĕ", "ę"),
        "t" to listOf("ţ", "ț"),
        "y" to listOf("ÿ"),
        "u" to listOf("ű", "ú", "ü", "û", "ù"),
        "i" to listOf("ł", "í", "ì", "î", "ï"),
        "o" to listOf("ő", "õ", "ó", "ò", "ö", "ô"),
        "a" to listOf("à", "â", "ä", "á", "ă", "ą"),
        "s" to listOf("š", "ś", "ş", "ș", "ß"),
        "d" to listOf("đ"),
        "z" to listOf("ž", "ź", "ż"),
        "c" to listOf("č", "ć", "ç"),
        "n" to listOf("ń", "ñ")
    )

    private fun showAlternateCharacters(anchor: View, baseKey: String): PopupWindow? {
        val options = alternateCharacters[baseKey] ?: return null
        val textColor = prefs.getInt("textColor", Color.WHITE)
        val keyColor = prefs.getInt("keyColor", Color.rgb(37, 55, 70))
        val keyShape = "PLUSH"

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = KeyShapeDrawable(
                keyColor, keyShape, resources.displayMetrics.density,                borderColor = prefs.getInt("characterBorderColor", Color.parseColor("#45B8E8"))
            )
        }
        lateinit var popup: PopupWindow
        options.forEach { character ->
            val key = TextView(this).apply {
                text = if (shiftState > 0) character.uppercase(Locale.getDefault()) else character
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(textColor)
                minWidth = dp(38)
                setPadding(dp(5), 0, dp(5), 0)
                setOnClickListener {
                    val output = if (shiftState > 0) character.uppercase(Locale.getDefault()) else character
                    currentInputConnection?.commitText(output, 1)
                    if (shiftState == 1) {
                        shiftState = 0
                        setInputView(createKeyboardView())
                    }
                    popup.dismiss()
                }
            }
            row.addView(key, LinearLayout.LayoutParams(dp(40), dp(42)))
        }

        popup = PopupWindow(
            row,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(8).toFloat()
            isOutsideTouchable = true
        }
        row.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val xOffset = (anchor.width - row.measuredWidth) / 2
        popup.showAsDropDown(anchor, xOffset, -dp(98))
        return popup
    }

    private fun handleKey(key: String) {
        val connection = currentInputConnection ?: return
        when (key) {
            "⇧" -> {
                val selected = connection.getSelectedText(0)?.toString()
                if (!selected.isNullOrEmpty()) {
                    if (selected != lastSelectionForCase) {
                        selectionCaseMode = 0
                    }
                    selectionCaseMode = (selectionCaseMode % 3) + 1
                    val transformed = when (selectionCaseMode) {
                        1 -> titleCaseWords(selected)
                        2 -> selected.uppercase(Locale.getDefault())
                        else -> selected.lowercase(Locale.getDefault())
                    }
                    replaceSelectionKeepingIt(transformed)
                    lastSelectionForCase = transformed
                    shiftState = 0
                } else {
                    lastSelectionForCase = null
                    selectionCaseMode = 0
                    shiftState = when (shiftState) {
                        0 -> 1
                        1 -> 2
                        else -> 0
                    }
                }
                setInputView(createKeyboardView())
            }
            "↵" -> performEnterAction()
            "SPACE", "SPACE_ICON" -> connection.commitText(" ", 1)
            "BARIS_BARU" -> connection.commitText("\n", 1)
            "?123" -> {
                if (numberMode && symbolPage == 2) {
                    symbolPage = 1
                } else {
                    numberMode = true
                    symbolPage = 1
                }
                setInputView(createKeyboardView())
            }
            "=\\<" -> {
                if (numberMode) {
                    symbolPage = when (symbolPage) {
                        1 -> 2
                        2 -> 1
                        else -> 2
                    }
                    setInputView(createKeyboardView())
                } else {
                    connection.commitText(key, 1)
                }
            }
            "⚙" -> {
                val settingsIntent = packageManager.getLaunchIntentForPackage(packageName)
                settingsIntent?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                if (settingsIntent != null) {
                    startActivity(settingsIntent)
                } else {
                    Toast.makeText(this, "Pengaturan KEYBOARIZ X tidak ditemukan", Toast.LENGTH_SHORT).show()
                }
            }
            "1+2" -> {                if (numberMode && symbolPage == 2) {
                    symbolPage = 3
                    setInputView(createKeyboardView())
                }
            }
            "!?#" -> {
                numberMode = true
                symbolPage = 2
                setInputView(createKeyboardView())
            }
            "ABC" -> {
                numberMode = false
                symbolPage = 1
                setInputView(createKeyboardView())
            }
            else -> {
                connection.commitText(if (shiftState > 0 && !numberMode) key.uppercase() else key, 1)
                if (shiftState == 1 && !numberMode) {
                    shiftState = 0
                    setInputView(createKeyboardView())
                }
            }
        }
    }

    private fun deleteLastRizboardText() {
        val connection = currentInputConnection ?: return
        val lastText = lastRizboardInsertedText
        if (lastText.isNullOrEmpty()) {
            Toast.makeText(this, "Belum ada teks RIZBOARD/CUSTOM yang dimasukkan.", Toast.LENGTH_SHORT).show()
            return
        }

        val beforeCursor = connection.getTextBeforeCursor(lastText.length, 0)?.toString().orEmpty()
        if (beforeCursor.endsWith(lastText)) {
            connection.deleteSurroundingText(lastText.length, 0)
            lastRizboardInsertedText = null
        } else {
            Toast.makeText(this, "Teks terakhir tidak tepat di belakang kursor.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun deleteOne() {
        val connection = currentInputConnection ?: return
        val selected = connection.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            connection.commitText("", 1)
            lastSelectionForCase = null
            selectionCaseMode = 0
        } else {
            connection.deleteSurroundingText(1, 0)
        }
    }

    private fun titleCaseWords(value: String): String {
        val locale = Locale.getDefault()
        return Regex("\\S+").replace(value) { match ->
            val word = match.value
            val firstLetter = word.indexOfFirst { it.isLetter() }
            if (firstLetter < 0) word
            else word.substring(0, firstLetter) +
                word[firstLetter].toString().uppercase(locale) +
                word.substring(firstLetter + 1).lowercase(locale)
        }
    }

    private fun replaceSelectionKeepingIt(replacement: String) {
        val connection = currentInputConnection ?: return
        val extracted = connection.getExtractedText(ExtractedTextRequest(), 0)
        val selectionStart = extracted?.selectionStart ?: -1
        val selectionEnd = extracted?.selectionEnd ?: -1
        connection.beginBatchEdit()
        try {
            connection.commitText(replacement, 1)
            if (selectionStart >= 0 && selectionEnd >= 0) {
                val selectionAnchor = minOf(selectionStart, selectionEnd)
                connection.setSelection(selectionAnchor, selectionAnchor + replacement.length)
            }
        } finally {
            connection.endBatchEdit()
        }
    }

    private fun stopDeleting() {
        deleting = false
        handler.removeCallbacks(deleteRepeat)
    }

    override fun onFinishInput() {
        stopDeleting()
        super.onFinishInput()
    }

    override fun onDestroy() {
        stopDeleting()
        clipboardManager.removePrimaryClipChangedListener(clipboardListener)
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun blendThemeColors(base: Int, tint: Int, tintAmount: Float): Int {
        val amount = tintAmount.coerceIn(0f, 1f)
        val inverse = 1f - amount
        return Color.rgb(
            (Color.red(base) * inverse + Color.red(tint) * amount).toInt(),
            (Color.green(base) * inverse + Color.green(tint) * amount).toInt(),
            (Color.blue(base) * inverse + Color.blue(tint) * amount).toInt()
        )
    }
}

/**
 * Tiny ant character drawn directly on a transparent, touch-through keyboard overlay.
 * No image/GIF assets are used and keyboard measurement remains unchanged.
 */

private fun characterAnimationSpeed(context: Context): Float {
    return when (context.getSharedPreferences("keyboard_settings", Context.MODE_PRIVATE)
        .getString("keyboard_animation_speed", "VERY_SLOW")) {
        "VERY_SLOW" -> 0.16f
        "SLOW" -> 0.35f
        "FAST" -> 1.55f
        else -> 1.0f
    }
}

private fun applyCharacterColor(view: View, context: Context) {
    val selected = context.getSharedPreferences("keyboard_settings", Context.MODE_PRIVATE)
        .getString("keyboard_character_color", "ORIGINAL") ?: "ORIGINAL"
    if (selected == "ORIGINAL") {
        view.setLayerType(View.LAYER_TYPE_NONE, null)
        return
    }
    val tint = try { Color.parseColor(selected) } catch (_: IllegalArgumentException) { return }
    val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = PorterDuffColorFilter(Color.argb(165, Color.red(tint), Color.green(tint), Color.blue(tint)), PorterDuff.Mode.SRC_ATOP)
    }
    view.setLayerType(View.LAYER_TYPE_HARDWARE, filterPaint)
}

private data class CharacterMotion(val x: Float, val y: Float, val angle: Float, val verticalSegment: Boolean = false)

/** Menghitung posisi dan arah semua karakter berdasarkan jalur yang dipilih. */
private fun calculateCharacterMotion(width: Int, height: Int, elapsed: Long, routeMode: String, zigzagHorizontalDuration: Long = 6200L): CharacterMotion {
    val w = width.toFloat()
    val h = height.toFloat()
    fun wrap(value: Float): Float = ((value % 1f) + 1f) % 1f
    fun angle(dx: Float, dy: Float): Float =
        Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()

    when (routeMode) {
        "STRAIGHT" -> {
            val phase = (elapsed % 30000L).toFloat() / 30000f
            val forward = phase < 0.5f
            val t = if (forward) phase * 2f else (1f - phase) * 2f
            return CharacterMotion(w * (0.08f + 0.84f * t), h * 0.53f, if (forward) 0f else 180f)
        }
        "WAVE" -> {
            val phase = (elapsed % 30000L).toFloat() / 30000f
            val forward = phase < 0.5f
            val t = if (forward) phase * 2f else (1f - phase) * 2f
            val direction = if (forward) 1f else -1f
            val wave = t * (Math.PI.toFloat() * 4f)
            val x = 0.08f + 0.84f * t
            val y = 0.50f + 0.27f * kotlin.math.sin(wave)
            val dx = 0.84f * direction
            val dy = 0.27f * 4f * Math.PI.toFloat() * kotlin.math.cos(wave) * direction
            return CharacterMotion(w * x, h * y, angle(dx, dy))
        }
        "CIRCLE" -> {
            val theta = elapsed.toFloat() / 6500f
            val x = 0.50f + 0.36f * kotlin.math.cos(theta)
            val y = 0.52f + 0.31f * kotlin.math.sin(theta)
            val dx = -0.36f * kotlin.math.sin(theta)
            val dy = 0.31f * kotlin.math.cos(theta)
            return CharacterMotion(w * x, h * y, angle(dx, dy))
        }
        "SNAKE" -> {
            // Gerak berkelok di seluruh area. Koordinat dibungkus seperti permainan ular klasik:
            // saat melewati satu tepi, karakter langsung muncul dari tepi yang berlawanan.
            val phase = elapsed.toFloat() / 1850f
            val rawX = 0.50f + 0.67f * kotlin.math.sin(phase) +
                0.14f * kotlin.math.sin(phase * 0.43f + 0.6f)
            val rawY = 0.50f + 0.66f * kotlin.math.sin(phase * 0.71f + 1.15f) +
                0.12f * kotlin.math.cos(phase * 1.37f)
            val dx = 0.67f * kotlin.math.cos(phase) +
                0.0602f * kotlin.math.cos(phase * 0.43f + 0.6f)
            val dy = 0.4686f * kotlin.math.cos(phase * 0.71f + 1.15f) -
                0.1644f * kotlin.math.sin(phase * 1.37f)
            return CharacterMotion(w * wrap(rawX), h * wrap(rawY), angle(dx, dy))
        }
        else -> {
            // Jalur Zig-zag bawaan dipertahankan sebagai pilihan default.
            val points = arrayOf(
                0.07f to 0.30f, 0.93f to 0.30f,
                0.93f to 0.47f, 0.07f to 0.47f,
                0.07f to 0.68f, 0.93f to 0.68f,
                0.93f to 0.87f, 0.07f to 0.87f
            )
            val durations = longArrayOf(zigzagHorizontalDuration, 1900L, zigzagHorizontalDuration, 1900L, zigzagHorizontalDuration, 1900L, zigzagHorizontalDuration, 2200L)
            val cycle = durations.sum()
            var remaining = elapsed % cycle
            var segment = 0
            while (segment < durations.lastIndex && remaining >= durations[segment]) {
                remaining -= durations[segment]
                segment++
            }
            val from = points[segment]
            val to = if (segment == points.lastIndex) points[0] else points[segment + 1]
            val t = (remaining.toFloat() / durations[segment]).coerceIn(0f, 1f)
            val eased = t * t * (3f - 2f * t)
            if (segment % 2 == 0) {
                val x = from.first + (to.first - from.first) * eased
                val y = from.second + (to.second - from.second) * eased
                return CharacterMotion(w * x, h * y, if (to.first >= from.first) 0f else 180f)
            }
            val controlX = if (from.first > 0.5f) 0.885f else 0.115f
            val controlY = (from.second + to.second) / 2f
            val q = 1f - t
            val x = q*q*from.first + 2f*q*t*controlX + t*t*to.first
            val y = q*q*from.second + 2f*q*t*controlY + t*t*to.second
            val dx = 2f*q*(controlX-from.first) + 2f*t*(to.first-controlX)
            val dy = 2f*q*(controlY-from.second) + 2f*t*(to.second-controlY)
            return CharacterMotion(w * x, h * y, angle(dx, dy), verticalSegment = true)
        }
    }
}

private class AntOverlayView(context: Context, private val routeMode: String, private val animationStartedAt: Long) : View(context) {
    private val density = resources.displayMetrics.density
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val legPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val shape = RectF()
    private val frame = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            invalidate()
            postDelayed(this, 34L)
        }
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false); applyCharacterColor(this, context)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(frame)
        post(frame)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frame)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val elapsed = ((android.os.SystemClock.uptimeMillis() - animationStartedAt) * characterAnimationSpeed(context)).toLong()
        val motion = calculateCharacterMotion(width, height, elapsed, routeMode)
        val x = motion.x
        val pathY = motion.y
        val heading = motion.angle


        // Saat bergerak ke kiri, balik sumbu kaki agar tetap menghadap permukaan keyboard.
        // Pada jalur naik/turun, tubuh ikut berputar sehingga kepala memimpin arah gerak.
        val headingNormalized = ((heading % 360f) + 360f) % 360f

        val antW = 29f * density
        val antH = 19f * density
        val phase = elapsed / 82f
        val bob = kotlin.math.abs(kotlin.math.sin(phase * 2f)).toFloat() * 0.8f * density
        val y = pathY + bob

        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(headingNormalized)
        if (headingNormalized > 90f && headingNormalized < 270f) {
            canvas.scale(1f, -1f)
        }

        // Enam kaki berada di sisi bawah badan, tidak ikut terbalik saat berbelok.
        legPaint.color = Color.rgb(47, 29, 24)
        legPaint.strokeWidth = 1.35f * density
        val anchors = floatArrayOf(-0.13f, 0.00f, 0.14f)
        for (i in anchors.indices) {
            val swing = kotlin.math.sin(phase + i * 2.1f).toFloat() * 2.5f * density
            val ax = anchors[i] * antW
            val hipY = 1.0f * density
            val side = if (i % 2 == 0) -1f else 1f
            canvas.drawLine(ax, hipY, ax - 3f * density + swing, hipY + 4.2f * density, legPaint)
            canvas.drawLine(ax - 3f * density + swing, hipY + 4.2f * density,
                ax - 5f * density + swing, hipY + 7f * density, legPaint)
            canvas.drawLine(ax, hipY, ax + 3f * density - swing, hipY + 4.2f * density, legPaint)
            canvas.drawLine(ax + 3f * density - swing, hipY + 4.2f * density,
                ax + 5f * density - swing, hipY + 7f * density, legPaint)
        }

        detailPaint.color = Color.rgb(51, 32, 26)
        detailPaint.strokeWidth = 1.1f * density
        canvas.drawLine(antW * 0.22f, -antH * 0.20f, antW * 0.31f, -antH * 0.48f, detailPaint)
        canvas.drawLine(antW * 0.31f, -antH * 0.48f, antW * 0.43f, -antH * 0.52f, detailPaint)
        canvas.drawLine(antW * 0.25f, -antH * 0.18f, antW * 0.39f, -antH * 0.35f, detailPaint)
        canvas.drawLine(antW * 0.39f, -antH * 0.35f, antW * 0.49f, -antH * 0.34f, detailPaint)

        bodyPaint.shader = android.graphics.LinearGradient(
            0f, -antH * 0.45f, 0f, antH * 0.55f,
            intArrayOf(Color.rgb(103, 66, 48), Color.rgb(44, 28, 23), Color.rgb(18, 14, 14)),
            null, android.graphics.Shader.TileMode.CLAMP
        )
        shape.set(-antW * 0.48f, -antH * 0.30f, -antW * 0.10f, antH * 0.30f)
        canvas.drawOval(shape, bodyPaint)
        bodyPaint.shader = null

        bodyPaint.color = Color.rgb(37, 24, 20)
        shape.set(-antW * 0.12f, -antH * 0.12f, antW * 0.16f, antH * 0.14f)
        canvas.drawOval(shape, bodyPaint)
        bodyPaint.color = Color.rgb(53, 32, 25)
        canvas.drawCircle(antW * 0.25f, -antH * 0.10f, antH * 0.30f, bodyPaint)

        bodyPaint.color = Color.rgb(10, 9, 9)
        canvas.drawCircle(antW * 0.34f, -antH * 0.16f, 1.0f * density, bodyPaint)
        bodyPaint.color = Color.argb(190, 245, 220, 194)
        canvas.drawCircle(antW * 0.35f, -antH * 0.19f, 0.35f * density, bodyPaint)

        canvas.restore()
    }
}

/**
 * Draws keyboard key shapes while keeping the actual Android Button view as the touch target.
 * For staggered styles the whole row (and therefore its touch targets) is shifted together.
 */
/** Capung tampak dari atas, mengikuti lintasan zig-zag semut dengan kecepatan sama. */
private class DragonflyOverlayView(context: Context, private val routeMode: String, private val animationStartedAt: Long) : View(context) {
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val frame = object : Runnable { override fun run() { if (!isAttachedToWindow) return; invalidate(); postDelayed(this, 34L) } }
    init { isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; setWillNotDraw(false); applyCharacterColor(this, context) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(frame); post(frame) }
    override fun onDetachedFromWindow() { removeCallbacks(frame); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas); if (width <= 0 || height <= 0) return
        val elapsed = ((android.os.SystemClock.uptimeMillis() - animationStartedAt) * characterAnimationSpeed(context)).toLong()
        val motion = calculateCharacterMotion(width, height, elapsed, routeMode)
        val x = motion.x
        val y = motion.y
        val angle = motion.angle
        val flap = kotlin.math.sin(elapsed / 95f * 2f).toFloat() * 2.2f * d
        // Keep the dorsal side facing the viewer; mirror horizontally rather than rolling upside down.
        val mirrorX = angle > 90f || angle < -90f
        val uprightAngle = when {
            angle > 90f -> angle - 180f
            angle < -90f -> angle + 180f
            else -> angle
        }
        canvas.save(); canvas.translate(x,y); canvas.rotate(uprightAngle)
        if (mirrorX) canvas.scale(-1f, 1f)
        // True top view: wings spread sideways, paired eyes and six legs visible.
        fill.color=Color.argb(115,135,220,245)
        val fore=Path().apply { moveTo(-1f*d,-1f*d); quadTo(-9f*d,-15f*d-flap,-22f*d,-17f*d-flap); quadTo(-17f*d,-5f*d,-1f*d,1f*d); close() }
        canvas.drawPath(fore,fill); canvas.save(); canvas.scale(1f,-1f); canvas.drawPath(fore,fill); canvas.restore()
        val hind=Path().apply { moveTo(-2f*d,0f); quadTo(-11f*d,10f*d+flap,-23f*d,13f*d+flap); quadTo(-18f*d,3f*d,-2f*d,-1f*d); close() }
        canvas.drawPath(hind,fill); canvas.save(); canvas.scale(1f,-1f); canvas.drawPath(hind,fill); canvas.restore()
        stroke.color=Color.argb(175,55,115,145); stroke.strokeWidth=0.65f*d
        canvas.drawLine(-2f*d,-1f*d,-19f*d,-15f*d-flap,stroke); canvas.drawLine(-2f*d,1f*d,-19f*d,15f*d+flap,stroke)
        stroke.color=Color.rgb(35,63,73); stroke.strokeWidth=1f*d
        for(i in 0..2) {
            val ax=(i*2-2)*2.2f*d
            val swing=kotlin.math.sin(elapsed/210f+i*1.8f).toFloat()*0.8f*d
            canvas.drawLine(ax,-1f*d,ax-3f*d+swing,-5f*d,stroke)
            canvas.drawLine(ax,1f*d,ax-3f*d+swing,5f*d,stroke)
        }
        fill.color=Color.rgb(37,105,119); canvas.drawRoundRect(android.graphics.RectF(-19f*d,-2.2f*d,3f*d,2.2f*d),2f*d,2f*d,fill)
        stroke.color=Color.rgb(150,208,207); stroke.strokeWidth=0.7f*d
        for(i in 1..4) canvas.drawLine((-17f+i*4f)*d,-1.8f*d,(-17f+i*4f)*d,1.8f*d,stroke)
        fill.color=Color.rgb(46,125,138); canvas.drawOval(android.graphics.RectF(-3f*d,-4f*d,6f*d,4f*d),fill)
        fill.color=Color.rgb(28,65,79); canvas.drawCircle(7f*d,0f,4.2f*d,fill)
        fill.color=Color.rgb(20,43,55)
        canvas.drawCircle(7.2f*d,-2.5f*d,2.0f*d,fill)
        canvas.drawCircle(7.2f*d,2.5f*d,2.0f*d,fill)
        fill.color=Color.rgb(205,245,245)
        canvas.drawCircle(7.9f*d,-3.0f*d,0.65f*d,fill)
        canvas.drawCircle(7.9f*d,2.0f*d,0.65f*d,fill)
        canvas.restore()
    }
}


/** Elang tampak atas dengan kepakan sayap lebar, bergerak pada jalur karakter yang sama. */
private class EagleOverlayView(context: Context, private val routeMode: String, private val animationStartedAt: Long) : View(context) {
    private val d = resources.displayMetrics.density
    private val feather = Paint(Paint.ANTI_ALIAS_FLAG)
    private val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val frame = object : Runnable {
        override fun run() { if (!isAttachedToWindow) return; invalidate(); postDelayed(this, 34L) }
    }
    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
        applyCharacterColor(this, context)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(frame); post(frame) }
    override fun onDetachedFromWindow() { removeCallbacks(frame); super.onDetachedFromWindow() }

    private fun drawWing(canvas: Canvas, side: Float, flap: Float) {
        canvas.save()
        canvas.scale(1f, side)
        canvas.rotate(flap, -1f*d, 0f)
        val wing = Path().apply {
            moveTo(-2f*d, -1.5f*d)
            quadTo(-12f*d, -8f*d, -30f*d, -24f*d)
            quadTo(-28f*d, -10f*d, -25f*d, -3f*d)
            quadTo(-20f*d, 5f*d, -3f*d, 5f*d)
            close()
        }
        feather.color = Color.rgb(75, 43, 31)
        canvas.drawPath(wing, feather)
        // Bulu primer berlapis di tepi luar sayap.
        for (i in 0..6) {
            val x = (-8f - i*3.0f)*d
            val y = (-5f - i*2.4f)*d
            val f = Path().apply {
                moveTo(x, y)
                quadTo(x-5f*d, y-2f*d, x-7f*d, y-7f*d)
                quadTo(x-2f*d, y-5f*d, x+1f*d, y+1f*d)
                close()
            }
            feather.color = if (i % 2 == 0) Color.rgb(48, 34, 31) else Color.rgb(96, 57, 39)
            canvas.drawPath(f, feather)
        }
        // Lapisan bulu cokelat pada bagian dalam sayap.
        for (i in 0..4) {
            val x = (-5f - i*3.2f)*d
            val y = (-2f - i*1.15f)*d
            feather.color = if (i % 2 == 0) Color.rgb(133, 78, 49) else Color.rgb(110, 62, 41)
            canvas.drawOval(android.graphics.RectF(x-3f*d, y-2f*d, x+3f*d, y+2f*d), feather)
        }
        detail.color = Color.argb(170, 30, 22, 20)
        detail.strokeWidth = 0.55f*d
        canvas.drawPath(wing, detail)
        canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val elapsed = ((android.os.SystemClock.uptimeMillis() - animationStartedAt) * characterAnimationSpeed(context)).toLong()
        val motion = calculateCharacterMotion(width, height, elapsed, routeMode)
        val angle = motion.angle
        val mirrorX = angle > 90f || angle < -90f
        val uprightAngle = when {
            angle > 90f -> angle - 180f
            angle < -90f -> angle + 180f
            else -> angle
        }
        val flap = kotlin.math.sin(elapsed / 230f).toFloat() * 23f
        canvas.save()
        canvas.translate(motion.x, motion.y)
        canvas.rotate(uprightAngle)
        if (mirrorX) canvas.scale(-1f, 1f)

        // Sayap kiri-kanan mengepak dari bahu; tubuh dan kepala tetap stabil.
        drawWing(canvas, -1f, -flap)
        drawWing(canvas, 1f, flap)

        // Ekor putih kipas.
        feather.color = Color.rgb(232, 226, 211)
        val tail = Path().apply {
            moveTo(-16f*d, -2f*d); quadTo(-25f*d, 0f, -22f*d, 7f*d)
            quadTo(-17f*d, 10f*d, -12f*d, 4f*d); close()
        }
        canvas.drawPath(tail, feather)
        feather.color = Color.rgb(190, 184, 172)
        for (i in 0..3) canvas.drawLine((-15f-i*1.2f)*d, 1f*d, (-21f+i*1.1f)*d, 5f*d, detail)

        // Badan cokelat, tengkuk putih, dan kepala elang menghadap ke depan.
        feather.color = Color.rgb(82, 48, 35)
        canvas.drawOval(android.graphics.RectF(-15f*d, -5.2f*d, 9f*d, 5.2f*d), feather)
        feather.color = Color.rgb(245, 240, 226)
        canvas.drawOval(android.graphics.RectF(2f*d, -4.2f*d, 12f*d, 4.2f*d), feather)
        feather.color = Color.rgb(255, 255, 247)
        canvas.drawCircle(10f*d, 0f, 4.2f*d, feather)
        feather.color = Color.rgb(239, 174, 35)
        val beak = Path().apply { moveTo(13f*d, -1.7f*d); lineTo(19f*d, 0f); lineTo(13f*d, 1.7f*d); close() }
        canvas.drawPath(beak, feather)
        feather.color = Color.rgb(25, 22, 20)
        canvas.drawCircle(10.8f*d, -1.4f*d, 0.65f*d, feather)
        canvas.drawCircle(10.8f*d, 1.4f*d, 0.65f*d, feather)
        canvas.restore()
    }
}

/** Mustang merah tampak atas, melaju di lintasan zig-zag yang sama dengan semut. */
private class MustangOverlayView(context: Context, private val routeMode: String, private val animationStartedAt: Long) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.8f * d
    }
    private val frame = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            invalidate()
            postDelayed(this, 34L)
        }
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false); applyCharacterColor(this, context)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(frame)
        post(frame)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frame)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val elapsed = ((android.os.SystemClock.uptimeMillis() - animationStartedAt) * characterAnimationSpeed(context)).toLong()
        val motion = calculateCharacterMotion(width, height, elapsed, routeMode)
        val x = motion.x
        val y = motion.y
        val angle = motion.angle

        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(angle)

        // Bayangan halus di bawah mobil.
        paint.color = Color.argb(65, 0, 0, 0)
        canvas.drawRoundRect(RectF(-17f*d, -7.5f*d + 1.2f*d, 17f*d, 7.5f*d + 1.2f*d), 5f*d, 5f*d, paint)

        // Empat ban; garis tapak bergerak untuk memberi kesan roda berputar.
        val wheelSpin = (elapsed / 42f) % 360f
        for (wx in listOf(-10.5f, 10.5f)) {
            for (wy in listOf(-7.2f, 7.2f)) {
                canvas.save()
                canvas.translate(wx*d, wy*d)
                paint.color = Color.rgb(18, 20, 23)
                canvas.drawRoundRect(RectF(-3.7f*d, -1.8f*d, 3.7f*d, 1.8f*d), 0.8f*d, 0.8f*d, paint)
                canvas.rotate(wheelSpin)
                paint.color = Color.rgb(115, 119, 124)
                canvas.drawLine(-2.5f*d, 0f, 2.5f*d, 0f, paint)
                canvas.restore()
            }
        }

        // Siluet bodi muscle car: moncong di depan (kanan), buritan di kiri.
        val body = Path().apply {
            moveTo(16.5f*d, 0f)
            lineTo(14.2f*d, -4.7f*d)
            quadTo(12.8f*d, -6.5f*d, 9f*d, -6.6f*d)
            lineTo(-9.5f*d, -6.4f*d)
            quadTo(-13.5f*d, -6.1f*d, -16f*d, -3.8f*d)
            lineTo(-17f*d, -2.5f*d)
            lineTo(-17f*d, 2.5f*d)
            lineTo(-16f*d, 3.8f*d)
            quadTo(-13.5f*d, 6.1f*d, -9.5f*d, 6.4f*d)
            lineTo(9f*d, 6.6f*d)
            quadTo(12.8f*d, 6.5f*d, 14.2f*d, 4.7f*d)
            close()
        }
        paint.color = Color.rgb(190, 20, 31)
        canvas.drawPath(body, paint)
        outline.color = Color.rgb(90, 8, 15)
        canvas.drawPath(body, outline)

        // Kap mesin, garis balap hitam kembar, dan atap kaca.
        paint.color = Color.rgb(225, 43, 48)
        canvas.drawRoundRect(RectF(5f*d, -5.1f*d, 13.4f*d, 5.1f*d), 2f*d, 2f*d, paint)
        paint.color = Color.rgb(24, 27, 31)
        canvas.drawRect(RectF(6.8f*d, -4.7f*d, 8.1f*d, 4.7f*d), paint)
        canvas.drawRect(RectF(10.1f*d, -4.7f*d, 11.4f*d, 4.7f*d), paint)

        paint.color = Color.rgb(29, 48, 61)
        canvas.drawRoundRect(RectF(-7.2f*d, -5.2f*d, 4.8f*d, 5.2f*d), 2.5f*d, 2.5f*d, paint)
        outline.color = Color.rgb(155, 174, 184)
        canvas.drawRoundRect(RectF(-7.2f*d, -5.2f*d, 4.8f*d, 5.2f*d), 2.5f*d, 2.5f*d, outline)
        paint.color = Color.rgb(43, 62, 74)
        canvas.drawRoundRect(RectF(-13.2f*d, -4.6f*d, -8.2f*d, 4.6f*d), 1.4f*d, 1.4f*d, paint)

        // Lampu depan dan lampu belakang.
        paint.color = Color.rgb(255, 242, 190)
        canvas.drawRoundRect(RectF(14f*d, -4.1f*d, 16f*d, -1.5f*d), 0.8f*d, 0.8f*d, paint)
        canvas.drawRoundRect(RectF(14f*d, 1.5f*d, 16f*d, 4.1f*d), 0.8f*d, 0.8f*d, paint)
        paint.color = Color.rgb(255, 75, 65)
        canvas.drawRect(RectF(-16.5f*d, -4.2f*d, -15.2f*d, -1.1f*d), paint)
        canvas.drawRect(RectF(-16.5f*d, 1.1f*d, -15.2f*d, 4.2f*d), paint)

        // Garis pemisah kap dan detail tengah.
        outline.color = Color.argb(160, 65, 8, 14)
        canvas.drawLine(5.2f*d, -5f*d, 5.2f*d, 5f*d, outline)
        canvas.restore()
    }
}

/** Side-view sport motorcycle with a helmeted rider, following the keyboard zig-zag route. */
private class MotorcycleOverlayView(context: Context, private val routeMode: String, private val animationStartedAt: Long) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val started = android.os.SystemClock.uptimeMillis()
    private val frame = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            invalidate()
            postDelayed(this, 34L)
        }
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false); applyCharacterColor(this, context)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(frame); post(frame) }
    override fun onDetachedFromWindow() { removeCallbacks(frame); super.onDetachedFromWindow() }

    private fun stroke(c: Canvas, color: Int, widthDp: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
        p.color = color
        p.style = Paint.Style.STROKE
        p.strokeWidth = widthDp * d
        c.drawLine(x1*d, y1*d, x2*d, y2*d, p)
        p.style = Paint.Style.FILL
    }
    private fun oval(c: Canvas, color: Int, l: Float, t: Float, r: Float, b: Float) {
        p.color = color
        p.style = Paint.Style.FILL
        c.drawOval(RectF(l*d, t*d, r*d, b*d), p)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val elapsed = ((android.os.SystemClock.uptimeMillis() - started) * characterAnimationSpeed(context)).toLong()
        val motion = calculateCharacterMotion(width, height, elapsed, routeMode, 7200L)
        val x = motion.x
        val y = motion.y
        val movingLeft = kotlin.math.cos(Math.toRadians(motion.angle.toDouble())) < 0.0
        val movingVertical = if (routeMode == "ZIGZAG") motion.verticalSegment else
            kotlin.math.abs(kotlin.math.sin(Math.toRadians(motion.angle.toDouble()))) >
                kotlin.math.abs(kotlin.math.cos(Math.toRadians(motion.angle.toDouble())))
        val faceLeft = movingLeft
        val verticalAngle = if (movingVertical) {
            if (kotlin.math.sin(Math.toRadians(motion.angle.toDouble())) >= 0.0) 90f else -90f
        } else 0f

        canvas.save()
        canvas.translate(x, y)
        if (verticalAngle != 0f) {
            canvas.rotate(verticalAngle)
        } else {
            canvas.scale(if (faceLeft) -1f else 1f, 1f)
        }
        val bob = kotlin.math.sin(elapsed / 180f).toFloat() * 0.45f * d
        canvas.translate(0f, bob)

        val black = Color.rgb(20, 24, 29)
        val rubber = Color.rgb(13, 16, 19)
        val metal = Color.rgb(170, 181, 190)
        val red = Color.rgb(194, 22, 37)
        val brightRed = Color.rgb(239, 48, 57)
        val suit = Color.rgb(31, 43, 58)

        // Soft shadow and the two wheels in clear side profile.
        p.color = Color.argb(55, 0, 0, 0)
        canvas.drawOval(RectF(-17f*d, 6f*d, 17f*d, 9f*d), p)
        val wheelSpin = (elapsed / 30f) % 360f
        for (wheelX in listOf(-11.5f, 11.5f)) {
            canvas.save()
            canvas.translate(wheelX*d, 4.2f*d)
            p.color = rubber
            canvas.drawCircle(0f, 0f, 4.5f*d, p)
            p.color = Color.rgb(125, 133, 140)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.0f*d
            canvas.drawCircle(0f, 0f, 2.7f*d, p)
            p.style = Paint.Style.FILL
            canvas.rotate(wheelSpin)
            for (i in 0 until 6) {
                canvas.rotate(60f)
                stroke(canvas, metal, 0.55f, -0.4f, 0f, 0.4f, 0f)
            }
            p.color = Color.rgb(68, 76, 84)
            canvas.drawCircle(0f, 0f, 0.8f*d, p)
            canvas.restore()
        }

        // Frame, swingarm, front fork and exhaust.
        stroke(canvas, metal, 1.35f, -11f, 2f, -1f, 1f)
        stroke(canvas, metal, 1.35f, -1f, 1f, 8.5f, 2f)
        stroke(canvas, metal, 1.5f, 8.5f, 2f, 11.5f, -1f)
        stroke(canvas, metal, 1.4f, 10f, 0f, 11.5f, 3.4f)
        stroke(canvas, Color.rgb(112, 121, 128), 2f, -7f, 5.7f, 2f, 5.7f)
        oval(canvas, Color.rgb(82, 91, 99), -3.8f, 0.7f, 4.1f, 5.1f)

        // Tail section, seat, fuel tank and angular front fairing.
        p.color = red
        val tail = Path().apply {
            moveTo(-15f*d, 0f); lineTo(-10f*d, -2.1f*d); lineTo(-5f*d, -2.2f*d)
            lineTo(-3f*d, 1.5f*d); lineTo(-11f*d, 2.4f*d); close()
        }
        canvas.drawPath(tail, p)
        p.color = black
        canvas.drawRoundRect(RectF(-9f*d, -3.2f*d, -2f*d, -1.2f*d), 1.2f*d, 1.2f*d, p)
        p.color = brightRed
        val tank = Path().apply {
            moveTo(-4f*d, -2.2f*d); quadTo(0f, -5.2f*d, 5f*d, -3f*d)
            lineTo(8f*d, -0.8f*d); lineTo(2f*d, 1.5f*d); lineTo(-3f*d, 0.5f*d); close()
        }
        canvas.drawPath(tank, p)
        p.color = red
        val fairing = Path().apply {
            moveTo(4f*d, -2.8f*d); quadTo(9f*d, -5.2f*d, 14f*d, -1.8f*d)
            lineTo(15.5f*d, 0.6f*d); lineTo(11f*d, 2.1f*d); lineTo(7f*d, 0.6f*d); close()
        }
        canvas.drawPath(fairing, p)
        p.color = Color.rgb(248, 239, 207)
        canvas.drawRoundRect(RectF(13f*d, -1.2f*d, 15.2f*d, 0.1f*d), 0.5f*d, 0.5f*d, p)
        stroke(canvas, Color.rgb(255, 95, 83), 0.8f, 7f, -2.3f, 12f, -1.7f)
        stroke(canvas, Color.rgb(95, 16, 27), 0.8f, -14f, 0.2f, -10f, 1.2f)

        // Helmeted rider leaning forward in a racing posture.
        stroke(canvas, suit, 3.6f, -3f, -3f, 3f, -5f)
        stroke(canvas, Color.rgb(73, 91, 111), 2.5f, -2f, -3.5f, 3f, -5f)
        stroke(canvas, suit, 2.2f, 2f, -4.5f, 8f, -1.8f)
        stroke(canvas, Color.rgb(190, 198, 205), 0.8f, 7f, -1.8f, 10f, -2.1f)
        stroke(canvas, suit, 3f, -2f, -1.5f, 3f, 2.8f)
        stroke(canvas, black, 3f, 2f, 1.2f, 7f, 4.4f)
        stroke(canvas, black, 2.5f, -2f, 1f, -7f, 4.2f)

        // Full-face helmet and dark visor, facing the direction of travel.
        oval(canvas, Color.rgb(12, 17, 23), -0.3f, -10.5f, 6.8f, -3.6f)
        p.color = Color.rgb(225, 232, 239)
        canvas.drawArc(RectF(0.2f*d, -10.1f*d, 6.1f*d, -4f*d), 205f, 175f, false, p)
        p.color = Color.rgb(27, 42, 57)
        canvas.drawRoundRect(RectF(4f*d, -8.1f*d, 7f*d, -5.2f*d), 0.8f*d, 0.8f*d, p)
        p.color = Color.WHITE
        canvas.drawOval(RectF(0.5f*d, -9.8f*d, 2.4f*d, -9.1f*d), p)

        canvas.restore()
    }
}


/** Ayam berjalan tampak samping dengan gerakan kaki bergantian di jalur zig-zag keyboard. */
private class ChickenOverlayView(context: Context, private val routeMode: String, private val animationStartedAt: Long) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val started = android.os.SystemClock.uptimeMillis()
    private val frame = object : Runnable {
        override fun run() { if (!isAttachedToWindow) return; invalidate(); postDelayed(this, 34L) }
    }
    init { isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; setWillNotDraw(false); applyCharacterColor(this, context) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(frame); post(frame) }
    override fun onDetachedFromWindow() { removeCallbacks(frame); super.onDetachedFromWindow() }

    private fun line(c: Canvas, color: Int, sw: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
        p.color = color; p.style = Paint.Style.STROKE; p.strokeWidth = sw*d
        c.drawLine(x1*d,y1*d,x2*d,y2*d,p); p.style = Paint.Style.FILL
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val elapsed = ((android.os.SystemClock.uptimeMillis() - started) * characterAnimationSpeed(context)).toLong()
        val motion = calculateCharacterMotion(width, height, elapsed, routeMode)
        val x = motion.x
        val y = motion.y
        val movingLeft = kotlin.math.cos(Math.toRadians(motion.angle.toDouble())) < 0.0
        val movingVertical = kotlin.math.abs(kotlin.math.sin(Math.toRadians(motion.angle.toDouble()))) >
            kotlin.math.abs(kotlin.math.cos(Math.toRadians(motion.angle.toDouble())))
        val faceLeft = movingLeft
        val verticalAngle = if (movingVertical) {
            if (kotlin.math.sin(Math.toRadians(motion.angle.toDouble())) >= 0.0) 90f else -90f
        } else 0f

        val phase = elapsed / 115f
        val step=kotlin.math.sin(phase).toFloat()
        val bob=kotlin.math.abs(kotlin.math.sin(phase*2f)).toFloat()*0.65f*d
        canvas.save(); canvas.translate(x,y+bob)
        if(verticalAngle!=0f) canvas.rotate(verticalAngle) else if(faceLeft) canvas.scale(-1f,1f)
        val white=Color.rgb(244,239,222); val shade=Color.rgb(207,197,174)
        val red=Color.rgb(198,35,43); val dark=Color.rgb(65,43,34); val orange=Color.rgb(235,139,35)
        // Bayangan
        p.color=Color.argb(42,0,0,0); canvas.drawOval(RectF(-13f*d,7f*d,14f*d,10f*d),p)
        // Kaki bergerak bergantian dengan telapak dan jari.
        for(i in 0..1) {
            val ph=phase+(if(i==0)0f else Math.PI.toFloat())
            val swing=kotlin.math.sin(ph).toFloat()
            val lift=kotlin.math.max(0f,kotlin.math.cos(ph)).toFloat()*1.8f
            val lx=if(i==0)-2.5f else 3.2f
            line(canvas,orange,1.45f,lx,4.2f,lx+swing*2.2f,7f-lift)
            line(canvas,orange,1.15f,lx+swing*2.2f,7f-lift,lx+swing*2.2f+2.3f,7.1f-lift)
            line(canvas,orange,1.0f,lx+swing*2.2f,7f-lift,lx+swing*2.2f-1.8f,7.2f-lift)
        }
        // Badan dan sayap tampak samping.
        p.color=white; canvas.drawOval(RectF(-11f*d,-5.2f*d,8f*d,5.4f*d),p)
        p.color=shade; canvas.drawOval(RectF(-7f*d,-2.8f*d,4.5f*d,4.5f*d),p)
        p.color=white
        val wing=Path().apply { moveTo(-5f*d,-1f*d); quadTo(-2f*d,-7f*d,4f*d,-3f*d); quadTo(2f*d,1f*d,-3f*d,2f*d); close() }
        canvas.drawPath(wing,p)
        p.color=shade; p.style=Paint.Style.STROKE; p.strokeWidth=0.65f*d; canvas.drawPath(wing,p); p.style=Paint.Style.FILL
        // Ekor bulu.
        p.color=white
        val tail=Path().apply { moveTo(-9f*d,-1f*d); lineTo(-15f*d,-5f*d); lineTo(-13f*d,0f); lineTo(-16f*d,3f*d); lineTo(-8f*d,3f*d); close() }
        canvas.drawPath(tail,p)
        // Leher, kepala, jengger dan pial.
        p.color=white; canvas.drawRoundRect(RectF(4f*d,-7f*d,9f*d,2f*d),2f*d,2f*d,p)
        canvas.drawCircle(8f*d,-7f*d,4.2f*d,p)
        p.color=red
        val comb=Path().apply { moveTo(5f*d,-10f*d); lineTo(4f*d,-13f*d); lineTo(7f*d,-11f*d); lineTo(8f*d,-14f*d); lineTo(10f*d,-10.5f*d); lineTo(11f*d,-12f*d); lineTo(12f*d,-8.5f*d); close() }
        canvas.drawPath(comb,p); canvas.drawOval(RectF(7f*d,-3.2f*d,10f*d,0.5f*d),p)
        // Paruh dan mata.
        p.color=orange
        val beak=Path().apply { moveTo(11.5f*d,-7.5f*d); lineTo(17f*d,-5.8f*d); lineTo(11.5f*d,-4.7f*d); close() }
        canvas.drawPath(beak,p)
        p.color=Color.rgb(25,25,25); canvas.drawCircle(9.5f*d,-8f*d,0.75f*d,p)
        p.color=Color.WHITE; canvas.drawCircle(9.7f*d,-8.2f*d,0.22f*d,p)
        canvas.restore()
    }
}

private class KeyShapeDrawable(
    private val fillColor: Int,
    private val shape: String,
    private val density: Float,
    private val inverted: Boolean = false,
    private val borderColor: Int? = null,
    private val outlineOnly: Boolean = false,
    private val boatLine: Boolean = false,
    private val pawPrint: Boolean = false,
    private val furryTexture: Boolean = false,
    private val furryPressed: Boolean = false
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var pressed = false

    override fun isStateful(): Boolean = true

    override fun onStateChange(state: IntArray): Boolean {
        val next = furryPressed && state.contains(android.R.attr.state_pressed)
        if (pressed == next) return false
        pressed = next
        invalidateSelf()
        return true
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val inset = 1.5f * density
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        if (rect.width() <= 0f || rect.height() <= 0f) return

        val radius = 13f * density
        if (outlineOnly) {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.65f * density
            paint.color = borderColor ?: Color.WHITE
            if (boatLine) {
                val path = Path()
                val cx = rect.centerX()
                if (inverted) {
                    path.moveTo(rect.left + 3f * density, rect.bottom - rect.height() * 0.28f)
                    path.quadTo(cx, rect.top - 1f * density, rect.right - 3f * density, rect.bottom - rect.height() * 0.28f)
                    path.quadTo(cx, rect.bottom + 1f * density, rect.left + 3f * density, rect.bottom - rect.height() * 0.28f)
                } else {
                    path.moveTo(rect.left + 3f * density, rect.top + rect.height() * 0.28f)
                    path.quadTo(cx, rect.bottom + 1f * density, rect.right - 3f * density, rect.top + rect.height() * 0.28f)
                    path.quadTo(cx, rect.top - 1f * density, rect.left + 3f * density, rect.top + rect.height() * 0.28f)
                }
                canvas.drawPath(path, paint)
            } else {
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
            paint.style = Paint.Style.FILL
            return
        }
        val shadow = RectF(rect).apply { offset(0f, (if (pressed) 0.8f else 2.4f) * density) }
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.argb(if (pressed) 48 else 70, 25, 15, 12)
        canvas.drawRoundRect(shadow, radius, radius, paint)

        val face = RectF(rect).apply {
            inset((if (pressed) 1.25f else 0.35f) * density, (if (pressed) 1.25f else 0.35f) * density)
            bottom -= (if (pressed) 0.7f else 2f) * density
        }
        paint.shader = android.graphics.LinearGradient(
            face.left, face.top, face.left, face.bottom,
            intArrayOf(
                Color.rgb((Color.red(fillColor) * 1.16f).toInt().coerceAtMost(255),
                    (Color.green(fillColor) * 1.16f).toInt().coerceAtMost(255),
                    (Color.blue(fillColor) * 1.16f).toInt().coerceAtMost(255)),
                fillColor,
                Color.rgb((Color.red(fillColor) * 0.82f).toInt().coerceAtLeast(0),
                    (Color.green(fillColor) * 0.82f).toInt().coerceAtLeast(0),
                    (Color.blue(fillColor) * 0.82f).toInt().coerceAtLeast(0))
            ),
            floatArrayOf(0f, 0.58f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
        paint.color = fillColor
        canvas.drawRoundRect(face, radius, radius, paint)
        paint.shader = null

        if (furryTexture) {
            // Serat bulu pendek yang halus, rapat, dan tidak mengganggu keterbacaan huruf.
            val furClip = Path().apply { addRoundRect(face, radius, radius, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(furClip)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.42f * density
            for (i in 0 until 72) {
                val x = face.left + face.width() * ((i * 37 % 101) / 100f)
                val y = face.top + face.height() * ((i * 61 % 97) / 100f)
                paint.color = if (i % 3 == 0) Color.argb(25, 255, 255, 255) else Color.argb(18, 125, 145, 160)
                canvas.drawLine(x, y, x + (if (i % 2 == 0) 1.2f else -0.8f) * density, y - 1.4f * density, paint)
            }
            canvas.restore()
            if (pawPrint) {
                paint.style = Paint.Style.FILL
                paint.color = Color.parseColor("#D96F9D")
                val cx = face.centerX()
                val cy = face.centerY() + 1.2f * density
                canvas.drawCircle(cx, cy + 1.8f * density, 2.2f * density, paint)
                canvas.drawCircle(cx - 3.0f * density, cy - 1.5f * density, 1.45f * density, paint)
                canvas.drawCircle(cx - 1.0f * density, cy - 3.4f * density, 1.45f * density, paint)
                canvas.drawCircle(cx + 1.0f * density, cy - 3.4f * density, 1.45f * density, paint)
                canvas.drawCircle(cx + 3.0f * density, cy - 1.5f * density, 1.45f * density, paint)
            }
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.9f * density
        paint.color = Color.argb(115, 255, 255, 255)
        val highlight = RectF(face).apply { inset(1.2f * density, 1.2f * density) }
        canvas.drawArc(highlight, 190f, 145f, false, paint)
        if (borderColor != null) {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.35f * density
            paint.color = borderColor
            canvas.drawRoundRect(face, radius, radius, paint)
        }
        paint.style = Paint.Style.FILL
        paint.shader = null
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}