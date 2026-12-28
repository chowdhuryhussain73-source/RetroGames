package com.retrogames.ps1.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.retrogames.ps1.data.EmulatorManager
import com.retrogames.ps1.data.LibraryStore
import com.retrogames.ps1.data.Ps1Scanner
import com.retrogames.ps1.model.GameEntry
import com.retrogames.ps1.model.GamePlatform
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : Activity() {

    private enum class Screen { SETUP, LIBRARY, SETTINGS }
    private enum class PlatformFilter(val label: String) {
        ALL("All"),
        PS1("PS1"),
        PSP("PSP"),
        SEGA("Sega");

        fun matches(p: GamePlatform): Boolean = when (this) {
            ALL -> true
            PS1 -> p == GamePlatform.PS1
            PSP -> p == GamePlatform.PSP
            SEGA -> p == GamePlatform.SEGA
        }
    }

    private lateinit var store: LibraryStore
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentScreen: Screen = Screen.LIBRARY
    private var activeFilter: PlatformFilter = PlatformFilter.ALL
    private var pendingImportPlatform: GamePlatform = GamePlatform.PS1
    private var games: List<GameEntry> = emptyList()
    private var setupStep: Int = 1
    private var lastAnalogMoveMs: Long = 0L
    private var lastFocusedGameUri: String? = null
    private var isScanning: Boolean = false

    private lateinit var rootLayout: LinearLayout
    private lateinit var headerCountView: TextView
    private lateinit var headerSettingsBtn: TextView
    private lateinit var contentFrame: FrameLayout
    private lateinit var footerHintView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = LibraryStore(applicationContext)
        games = store.loadGames()

        buildShell()
        setContentView(rootLayout)

        currentScreen = if (!store.setupCompleted) Screen.SETUP else Screen.LIBRARY
        renderScreen()
    }

    override fun onResume() {
        super.onResume()
        updateHeaderCount()
        if (currentScreen == Screen.SETUP && setupStep == 1) {
            renderScreen()
        }
    }

    override fun onDestroy() {
        UiTheme.clearThumbCache()
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun buildShell() {
        val hPad = UiTheme.dp(this, 24)
        val vPad = UiTheme.dp(this, 16)

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiTheme.BG_CHARCOAL)
            setPadding(hPad, vPad, hPad, UiTheme.dp(this@MainActivity, 12))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(this@MainActivity, 48)
            ).apply {
                bottomMargin = UiTheme.dp(this@MainActivity, 10)
            }
        }

        val logoDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(UiTheme.ACCENT_PURPLE)
            }
            layoutParams = LinearLayout.LayoutParams(
                UiTheme.dp(this@MainActivity, 12),
                UiTheme.dp(this@MainActivity, 12)
            ).apply {
                rightMargin = UiTheme.dp(this@MainActivity, 10)
            }
        }

        val titleTv = TextView(this).apply {
            text = "Retro Games"
            setTextColor(UiTheme.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                rightMargin = UiTheme.dp(this@MainActivity, 12)
            }
        }

        headerCountView = TextView(this).apply {
            setTextColor(UiTheme.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(
                UiTheme.dp(this@MainActivity, 10),
                UiTheme.dp(this@MainActivity, 3),
                UiTheme.dp(this@MainActivity, 10),
                UiTheme.dp(this@MainActivity, 3)
            )
            background = GradientDrawable().apply {
                cornerRadius = UiTheme.dp(this@MainActivity, 10).toFloat()
                setColor(UiTheme.BG_SURFACE)
                setStroke(UiTheme.dp(this@MainActivity, 1), UiTheme.BORDER_SUBTLE)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        headerSettingsBtn = createButton("⚙ Settings", primary = false) {
            currentScreen = if (currentScreen == Screen.SETTINGS) Screen.LIBRARY else Screen.SETTINGS
            renderScreen()
        }
        headerSettingsBtn.setPadding(
            UiTheme.dp(this, 14),
            UiTheme.dp(this, 6),
            UiTheme.dp(this, 14),
            UiTheme.dp(this, 6)
        )

        header.addView(logoDot)
        header.addView(titleTv)
        header.addView(headerCountView)
        header.addView(spacer)
        header.addView(headerSettingsBtn)

        val divider = View(this).apply {
            setBackgroundColor(UiTheme.BORDER_SUBTLE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(this@MainActivity, 1)
            ).apply {
                bottomMargin = UiTheme.dp(this@MainActivity, 10)
            }
        }

        contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        footerHintView = TextView(this).apply {
            text = "D-Pad: Navigate  •  A / OK: Play  •  L1 / R1: Platform  •  X / Hold OK: Options  •  Y: Rescan  •  Select: Settings"
            setTextColor(UiTheme.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = UiTheme.dp(this@MainActivity, 8)
            }
        }

        rootLayout.addView(header)
        rootLayout.addView(divider)
        rootLayout.addView(contentFrame)
        rootLayout.addView(footerHintView)

        updateHeaderCount()
    }

    private fun updateHeaderCount() {
        val label = if (games.size == 1) "1 Game" else "${games.size} Games"
        headerCountView.text = if (isScanning) "Scanning..." else "$label  •  PS1 / PSP / Sega"
        headerSettingsBtn.text = if (currentScreen == Screen.SETTINGS) "← Library" else "⚙ Settings"
    }

    private fun renderScreen() {
        updateHeaderCount()
        contentFrame.removeAllViews()
        val view = when (currentScreen) {
            Screen.SETUP -> buildSetupWizardView()
            Screen.LIBRARY -> buildLibraryScreen()
            Screen.SETTINGS -> buildSettingsView()
        }
        contentFrame.addView(view)
        contentFrame.post {
            findFirstFocusable(view)?.requestFocus()
        }
    }

    // -------------------------------------------------------------------------
    // FIRST-TIME SETUP WIZARD
    // -------------------------------------------------------------------------
    private fun buildSetupWizardView(): View {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val pad = UiTheme.dp(this@MainActivity, 20)
            setPadding(pad, pad, pad, pad)
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = UiTheme.dp(this@MainActivity, 24)
            setPadding(pad, pad, pad, pad)
            background = UiTheme.cardBackground(this@MainActivity, focused = false, radiusDp = 10)
            layoutParams = LinearLayout.LayoutParams(
                UiTheme.dp(this@MainActivity, 660).coerceAtMost(resources.displayMetrics.widthPixels - UiTheme.dp(this@MainActivity, 64)),
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val stepBadge = TextView(this).apply {
            text = "FIRST-TIME SETUP  •  STEP $setupStep OF 4"
            setTextColor(UiTheme.ACCENT_PURPLE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = UiTheme.dp(this@MainActivity, 8)
            }
        }
        panel.addView(stepBadge)

        when (setupStep) {
            1 -> {
                val ps1Emu = EmulatorManager.detectInstalled(this, GamePlatform.PS1)
                val pspEmu = EmulatorManager.detectInstalled(this, GamePlatform.PSP)
                val segaEmu = EmulatorManager.detectInstalled(this, GamePlatform.SEGA)

                panel.addView(makeHeading("Emulator Check"))
                panel.addView(
                    makeBody(
                        "• PS1: ${ps1Emu?.name ?: "Missing (DuckStation recommended)"}\n" +
                            "• PSP: ${pspEmu?.name ?: "Missing (PPSSPP recommended)"}\n" +
                            "• Sega: ${segaEmu?.name ?: "Missing (Lemuroid / MD.emu recommended)"}\n\n" +
                            "Install the emulators for the platforms you want to play."
                    )
                )
                val btnRow = makeButtonRow()
                if (ps1Emu == null) {
                    btnRow.addView(createButton("DuckStation", primary = false) {
                        EmulatorManager.openInstallPage(this, GamePlatform.PS1)
                    })
                    btnRow.addView(spaceH(8))
                }
                if (pspEmu == null) {
                    btnRow.addView(createButton("PPSSPP", primary = false) {
                        EmulatorManager.openInstallPage(this, GamePlatform.PSP)
                    })
                    btnRow.addView(spaceH(8))
                }
                if (segaEmu == null) {
                    btnRow.addView(createButton("Lemuroid", primary = false) {
                        EmulatorManager.openInstallPage(this, GamePlatform.SEGA)
                    })
                    btnRow.addView(spaceH(8))
                }
                btnRow.addView(createButton("Next", primary = true) {
                    setupStep = 2
                    renderScreen()
                })
                panel.addView(btnRow)
            }

            2 -> {
                panel.addView(makeHeading("BIOS Setup (PS1)"))
                panel.addView(
                    makeBody(
                        "PS1 BIOS files are required where applicable and must be supplied from your own legally obtained console.\n\n" +
                            "PPSSPP and most Sega Genesis emulators do not require BIOS files.\n\n" +
                            "Current BIOS: ${store.biosFileName ?: "Not selected"}"
                    )
                )
                val btnRow = makeButtonRow()
                btnRow.addView(createButton("Select BIOS File", primary = true) {
                    pickBiosFile()
                })
                btnRow.addView(spaceH(10))
                btnRow.addView(createButton("Continue", primary = false) {
                    setupStep = 3
                    renderScreen()
                })
                panel.addView(btnRow)
            }

            3 -> {
                val folders = store.getPlatformFolders()
                panel.addView(makeHeading("Import Game Folders"))
                panel.addView(
                    makeBody(
                        "Pick folders for any platform you own games for:\n" +
                            "• PS1: .cue, .bin, .iso, .chd, .pbp\n" +
                            "• PSP (PPSSPP): .iso, .cso, .chd, .pbp\n" +
                            "• Sega: .md, .gen, .smd, .bin, .sms, .gg, .cdi, .gdi, .cue, .chd, .zip\n\n" +
                            "Folders added: ${folders.size}"
                    )
                )
                val btnRow = makeButtonRow()
                btnRow.addView(createButton("Add PS1 Folder", primary = false) {
                    pickGameFolder(GamePlatform.PS1, advanceSetupAfterPick = false)
                })
                btnRow.addView(spaceH(8))
                btnRow.addView(createButton("Add PSP Folder", primary = false) {
                    pickGameFolder(GamePlatform.PSP, advanceSetupAfterPick = false)
                })
                btnRow.addView(spaceH(8))
                btnRow.addView(createButton("Add Sega Folder", primary = false) {
                    pickGameFolder(GamePlatform.SEGA, advanceSetupAfterPick = false)
                })
                btnRow.addView(spaceH(8))
                btnRow.addView(createButton("Continue", primary = true) {
                    setupStep = 4
                    renderScreen()
                })
                panel.addView(btnRow)
            }

            else -> {
                val folderCount = store.getPlatformFolders().size
                panel.addView(makeHeading("Ready to Scan & Play"))
                panel.addView(
                    makeBody(
                        "Folders configured: $folderCount\n\n" +
                            "Retro Games shows ONLY real local game files stored in your selected folders."
                    )
                )
                val btnRow = makeButtonRow()
                btnRow.addView(createButton("Scan & Open Library", primary = true) {
                    store.setupCompleted = true
                    currentScreen = Screen.LIBRARY
                    if (folderCount > 0) {
                        rescanLibrary(showToast = true)
                    } else {
                        renderScreen()
                    }
                })
                btnRow.addView(spaceH(10))
                btnRow.addView(createButton("Back", primary = false) {
                    setupStep = 3
                    renderScreen()
                })
                panel.addView(btnRow)
            }
        }

        center.addView(panel)
        scroll.addView(center)
        return scroll
    }

    // -------------------------------------------------------------------------
    // LIBRARY WITH PLATFORM FILTER TABS (ALL / PS1 / PSP / SEGA)
    // -------------------------------------------------------------------------
    private fun buildLibraryScreen(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Platform filter bar
        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = UiTheme.dp(this@MainActivity, 12)
            }
        }

        for (filter in PlatformFilter.values()) {
            val count = games.count { filter.matches(it.platform) }
            val selected = activeFilter == filter
            val btn = TextView(this).apply {
                id = View.generateViewId()
                text = "${filter.label} ($count)"
                isFocusable = true
                isClickable = true
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(if (selected) Color.WHITE else UiTheme.TEXT_SECONDARY)
                setPadding(
                    UiTheme.dp(this@MainActivity, 14),
                    UiTheme.dp(this@MainActivity, 6),
                    UiTheme.dp(this@MainActivity, 14),
                    UiTheme.dp(this@MainActivity, 6)
                )
                background = UiTheme.buttonBackground(this@MainActivity, focused = false, primary = selected)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    rightMargin = UiTheme.dp(this@MainActivity, 8)
                }
                setOnFocusChangeListener { v, hasFocus ->
                    v.background = UiTheme.buttonBackground(this@MainActivity, focused = hasFocus, primary = selected)
                }
                setOnClickListener {
                    activeFilter = filter
                    renderScreen()
                }
            }
            tabsRow.addView(btn)
        }

        col.addView(tabsRow)

        val filtered = games.filter { activeFilter.matches(it.platform) }
        val body = if (filtered.isEmpty()) {
            buildEmptyLibraryView()
        } else {
            buildLibraryGridView(filtered)
        }
        col.addView(
            body,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        return col
    }

    private fun buildEmptyLibraryView(): View {
        val label = if (activeFilter == PlatformFilter.ALL) "Retro" else activeFilter.label
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(UiTheme.dp(this@MainActivity, 24), UiTheme.dp(this@MainActivity, 24), UiTheme.dp(this@MainActivity, 24), UiTheme.dp(this@MainActivity, 24))
        }

        val heading = TextView(this).apply {
            text = "No $label Games Found"
            setTextColor(UiTheme.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = UiTheme.dp(this@MainActivity, 8)
            }
        }

        val body = TextView(this).apply {
            text = "Your game library is empty. Import PS1, PSP (PPSSPP), or Sega game files stored on this device."
            setTextColor(UiTheme.TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = UiTheme.dp(this@MainActivity, 18)
            }
        }

        val row = makeButtonRow().apply { gravity = Gravity.CENTER }
        row.addView(createButton("Import Games", primary = true) {
            showImportPlatformDialog()
        })
        if (store.getPlatformFolders().isNotEmpty()) {
            row.addView(spaceH(12))
            row.addView(createButton("Rescan Library", primary = false) {
                rescanLibrary(showToast = true)
            })
        }

        box.addView(heading)
        box.addView(body)
        box.addView(row)
        return box
    }

    private fun buildLibraryGridView(list: List<GameEntry>): View {
        val dm = resources.displayMetrics
        val cols = 4
        val gap = UiTheme.dp(this, 14)
        val availW = dm.widthPixels - UiTheme.dp(this, 48) - UiTheme.dp(this, 4)
        val cardW = ((availW - gap * (cols - 1)) / cols).coerceAtLeast(UiTheme.dp(this, 150))
        val coverH = UiTheme.dp(this, 96)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = UiTheme.dp(this@MainActivity, 2)
            setPadding(pad, pad, pad, UiTheme.dp(this@MainActivity, 16))
        }

        var rowLayout: LinearLayout? = null
        val lastPlayedUri = store.lastPlayedUri

        list.forEachIndexed { idx, game ->
            if (idx % cols == 0) {
                rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = UiTheme.dp(this@MainActivity, 14)
                    }
                }
                container.addView(rowLayout)
            }

            val card = createGameCard(game, cardW, coverH, isLastPlayed = game.uriString == lastPlayedUri)
            val lp = card.layoutParams as LinearLayout.LayoutParams
            lp.rightMargin = if (idx % cols == cols - 1) 0 else gap
            card.layoutParams = lp
            rowLayout?.addView(card)
        }

        scroll.addView(container)
        return scroll
    }

    private fun createGameCard(
        game: GameEntry,
        widthPx: Int,
        coverHeightPx: Int,
        isLastPlayed: Boolean
    ): LinearLayout {
        val platColor = Color.parseColor(game.platform.badgeColorHex)
        val card = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isClickable = true
            isLongClickable = true
            background = UiTheme.cardBackground(this@MainActivity, focused = false)
            val pad = UiTheme.dp(this@MainActivity, 10)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(widthPx, LinearLayout.LayoutParams.WRAP_CONTENT)
            contentDescription = "${game.platform.label} ${game.title}"
        }

        if (game.coverUriString != null) {
            val coverIv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.parseColor("#11131B"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    coverHeightPx
                ).apply {
                    bottomMargin = UiTheme.dp(this@MainActivity, 8)
                }
            }
            card.addView(coverIv)
            ioExecutor.execute {
                val bmp = UiTheme.decodeThumbnail(this, game.coverUriString, targetSize = 220)
                if (bmp != null) {
                    mainHandler.post { coverIv.setImageBitmap(bmp) }
                }
            }
        } else {
            val extBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#12141E"))
                setPadding(
                    UiTheme.dp(this@MainActivity, 10),
                    UiTheme.dp(this@MainActivity, 8),
                    UiTheme.dp(this@MainActivity, 10),
                    UiTheme.dp(this@MainActivity, 8)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    UiTheme.dp(this@MainActivity, 40)
                ).apply {
                    bottomMargin = UiTheme.dp(this@MainActivity, 8)
                }
            }
            val fmtTv = TextView(this).apply {
                text = "${game.platform.label.uppercase(Locale.ROOT)}  •  .${game.extension.uppercase(Locale.ROOT)}"
                setTextColor(platColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
            }
            extBox.addView(fmtTv)
            if (isLastPlayed) {
                extBox.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                extBox.addView(TextView(this).apply {
                    text = "LAST"
                    setTextColor(UiTheme.ACCENT_BLUE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                    typeface = Typeface.DEFAULT_BOLD
                })
            }
            card.addView(extBox)
        }

        val titleTv = TextView(this).apply {
            text = game.title
            setTextColor(UiTheme.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = UiTheme.dp(this@MainActivity, 8)
            }
        }

        val playBadge = TextView(this).apply {
            text = "▶ Play"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(
                UiTheme.dp(this@MainActivity, 10),
                UiTheme.dp(this@MainActivity, 4),
                UiTheme.dp(this@MainActivity, 10),
                UiTheme.dp(this@MainActivity, 4)
            )
            background = GradientDrawable().apply {
                cornerRadius = UiTheme.dp(this@MainActivity, 5).toFloat()
                setColor(UiTheme.ACCENT_BLUE)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        card.addView(titleTv)
        card.addView(playBadge)

        card.setOnFocusChangeListener { v, hasFocus ->
            v.background = UiTheme.cardBackground(this, focused = hasFocus)
            playBadge.background = GradientDrawable().apply {
                cornerRadius = UiTheme.dp(this@MainActivity, 5).toFloat()
                setColor(if (hasFocus) platColor else UiTheme.ACCENT_BLUE)
            }
            if (hasFocus) lastFocusedGameUri = game.uriString
        }

        card.setOnClickListener { launchGameValidated(game) }
        card.setOnLongClickListener {
            showGameOptionsDialog(game)
            true
        }
        return card
    }

    // -------------------------------------------------------------------------
    // SETTINGS (EXACTLY THE 6 REQUESTED ITEMS)
    // -------------------------------------------------------------------------
    private fun buildSettingsView(): View {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = UiTheme.dp(this@MainActivity, 4)
            setPadding(pad, pad, pad, UiTheme.dp(this@MainActivity, 16))
        }

        val ps1Emu = EmulatorManager.detectInstalled(this, GamePlatform.PS1)
        val pspEmu = EmulatorManager.detectInstalled(this, GamePlatform.PSP)
        val segaEmu = EmulatorManager.detectInstalled(this, GamePlatform.SEGA)

        val emuSummary = "PS1: ${ps1Emu?.name ?: "Missing"}  •  PSP: ${pspEmu?.name ?: "Missing"}  •  Sega: ${segaEmu?.name ?: "Missing"}"
        val biosStatus = if (Ps1Scanner.isDocumentReadable(this, store.biosUriString)) {
            "Selected: ${store.biosFileName ?: "BIOS file"}"
        } else {
            "Not configured (user-supplied PS1 console BIOS)"
        }

        val items = listOf(
            Triple("Import Games", "Choose PS1, PSP (PPSSPP), or Sega folder to import") {
                showImportPlatformDialog()
            },
            Triple("Rescan Library", "Re-check ${store.getPlatformFolders().size} folder(s) & remove deleted files") {
                rescanLibrary(showToast = true)
            },
            Triple("Emulator Status", emuSummary) {
                showEmulatorStatusDialog()
            },
            Triple("BIOS Status", biosStatus) {
                pickBiosFile()
            },
            Triple("Controller Settings", "View D-pad, A/B/X/Y, L1/R1, Start/Select & USB gamepad status") {
                showControllerInfoDialog()
            },
            Triple("About Retro Games", "v1.1.0  •  PS1 / PSP / Sega  •  No ads, no internet, local-only") {
                showAboutDialog()
            }
        )

        for ((title, subtitle, onClick) in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                isFocusable = true
                isClickable = true
                background = UiTheme.cardBackground(this@MainActivity, focused = false)
                val pad = UiTheme.dp(this@MainActivity, 16)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = UiTheme.dp(this@MainActivity, 10)
                }
            }
            row.addView(TextView(this).apply {
                text = title
                setTextColor(UiTheme.TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            row.addView(TextView(this).apply {
                text = subtitle
                setTextColor(UiTheme.TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = UiTheme.dp(this@MainActivity, 3)
                }
            })
            row.setOnFocusChangeListener { v, hasFocus ->
                v.background = UiTheme.cardBackground(this, focused = hasFocus)
            }
            row.setOnClickListener { onClick() }
            col.addView(row)
        }

        scroll.addView(col)
        return scroll
    }

    private fun showImportPlatformDialog() {
        val options = arrayOf(
            "PlayStation 1 (PS1)  — .cue / .bin / .iso / .chd / .pbp",
            "PSP (PPSSPP)  — .iso / .cso / .chd / .pbp",
            "Sega (Genesis / SMS / GG / Dreamcast)  — .md / .gen / .bin / .cdi / .gdi / .zip"
        )
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Select Platform Folder to Import")
            .setItems(options) { _, which ->
                val plat = when (which) {
                    1 -> GamePlatform.PSP
                    2 -> GamePlatform.SEGA
                    else -> GamePlatform.PS1
                }
                pickGameFolder(plat, advanceSetupAfterPick = false)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showEmulatorStatusDialog() {
        val platforms = GamePlatform.values()
        val items = platforms.map { p ->
            val emu = EmulatorManager.detectInstalled(this, p)
            if (emu != null) {
                "${p.label}: Installed (${emu.name})"
            } else {
                "${p.label}: Missing — Tap to install ${EmulatorManager.recommendedName(p)}"
            }
        }.toTypedArray()

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Emulator Status")
            .setItems(items) { _, which ->
                val p = platforms[which]
                if (EmulatorManager.detectInstalled(this, p) == null) {
                    EmulatorManager.openInstallPage(this, p)
                } else {
                    Toast.makeText(this, "${p.label} emulator is ready.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    // -------------------------------------------------------------------------
    // SAF PICKERS & STRICT LOCAL SCANNING
    // -------------------------------------------------------------------------
    private fun pickGameFolder(platform: GamePlatform, advanceSetupAfterPick: Boolean) {
        pendingImportPlatform = platform
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                )
            }
            val code = if (advanceSetupAfterPick) REQ_PICK_FOLDER_SETUP else REQ_PICK_FOLDER_LIBRARY
            startActivityForResult(intent, code)
        } catch (_: Throwable) {
            Toast.makeText(this, "Folder picker is unavailable on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pickBiosFile() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                )
            }
            startActivityForResult(intent, REQ_PICK_BIOS)
        } catch (_: Throwable) {
            Toast.makeText(this, "File picker is unavailable on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Using standard framework onActivityResult to stay zero-AndroidX and ultra-lightweight")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data.data ?: return

        try {
            val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            contentResolver.takePersistableUriPermission(uri, flags or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Throwable) {
        }

        when (requestCode) {
            REQ_PICK_BIOS -> {
                store.biosUriString = uri.toString()
                store.biosFileName = Ps1Scanner.getDisplayName(this, uri)
                Toast.makeText(this, "BIOS selected: ${store.biosFileName}", Toast.LENGTH_SHORT).show()
                if (currentScreen == Screen.SETUP) setupStep = 3
                renderScreen()
            }
            REQ_PICK_FOLDER_SETUP -> {
                store.addPlatformFolder(uri.toString(), pendingImportPlatform)
                setupStep = 4
                renderScreen()
            }
            REQ_PICK_FOLDER_LIBRARY -> {
                store.addPlatformFolder(uri.toString(), pendingImportPlatform)
                store.setupCompleted = true
                currentScreen = Screen.LIBRARY
                rescanLibrary(showToast = true)
            }
        }
    }

    private fun rescanLibrary(showToast: Boolean) {
        if (isScanning) return
        val folders = store.getPlatformFolders()
        if (folders.isEmpty()) {
            games = emptyList()
            store.saveGames(emptyList())
            renderScreen()
            if (showToast) Toast.makeText(this, "No game folder selected yet.", Toast.LENGTH_SHORT).show()
            return
        }

        isScanning = true
        updateHeaderCount()
        val allowPbpForPs1 = EmulatorManager.supportsPbp(this, GamePlatform.PS1)
        val prev = games

        ioExecutor.execute {
            val scanned = Ps1Scanner.scanPlatformFolders(this, folders, allowPbpForPs1, prev)
            store.saveGames(scanned)
            mainHandler.post {
                isScanning = false
                games = scanned
                if (currentScreen == Screen.LIBRARY) {
                    renderScreen()
                } else {
                    updateHeaderCount()
                }
                if (showToast) {
                    Toast.makeText(this, "Found ${scanned.size} local game(s).", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // STRICT FILE VALIDATION & EMULATOR LAUNCH
    // -------------------------------------------------------------------------
    private fun launchGameValidated(game: GameEntry) {
        val allowPbp = EmulatorManager.supportsPbp(this, GamePlatform.PS1)
        if (!Ps1Scanner.validateGameFileExists(this, game.uriString, game.extension, game.platform, allowPbp)) {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Game File Not Found")
                .setMessage("\"${game.fileName}\" is missing or inaccessible. Rescan your library to update it.")
                .setPositiveButton("Rescan") { _, _ -> rescanLibrary(showToast = true) }
                .setNegativeButton("Close", null)
                .show()
            return
        }

        val emu = EmulatorManager.detectInstalled(this, game.platform)
        if (emu == null) {
            val recName = EmulatorManager.recommendedName(game.platform)
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("${game.platform.label} Emulator Required")
                .setMessage("Install $recName (or another compatible ${game.platform.label} emulator) to play this game.")
                .setPositiveButton("Install $recName") { _, _ ->
                    EmulatorManager.openInstallPage(this, game.platform)
                }
                .setNegativeButton("Close", null)
                .show()
            return
        }

        val launched = EmulatorManager.launchGame(this, emu, Uri.parse(game.uriString))
        if (launched) {
            games = store.markGamePlayed(game.uriString)
            updateHeaderCount()
        } else {
            Toast.makeText(this, "Could not launch game in ${emu.name}.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showGameOptionsDialog(game: GameEntry) {
        val options = arrayOf("Play", "Remove from Library (keeps file)")
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("${game.platform.label} — ${game.title}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchGameValidated(game)
                    1 -> {
                        games = store.removeGameFromLibrary(game.uriString)
                        renderScreen()
                        Toast.makeText(this, "Removed from library. Original file kept.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showControllerInfoDialog() {
        val gamepads = InputDevice.getDeviceIds().toList()
            .mapNotNull { InputDevice.getDevice(it) }
            .filter {
                (it.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                    (it.sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            }
            .map { it.name }

        val connectedText = if (gamepads.isEmpty()) "None detected" else gamepads.joinToString("\n• ", prefix = "• ")
        val msg = """
            Connected Controllers:
            $connectedText

            Controls:
            • D-Pad / Left Stick: Navigate
            • A / OK / Enter: Play / Select
            • L1 / R1: Switch Platform (All / PS1 / PSP / Sega)
            • B / Back: Return to Library
            • X / Hold OK / Menu: Game Options
            • Y: Rescan Library
            • Start: Launch Last Played / Selected
            • Select: Open Settings
        """.trimIndent()

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Controller Settings")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showAboutDialog() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("About Retro Games")
            .setMessage(
                "Version 1.1.0\n\n" +
                    "Lightweight PS1, PSP (PPSSPP), and Sega launcher designed for 1GB–2GB RAM Android TV boxes.\n\n" +
                    "• No ads or tracking\n" +
                    "• No internet permissions\n" +
                    "• No preloaded games or fake covers\n" +
                    "• Local SAF storage detection only"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    // -------------------------------------------------------------------------
    // FULL CONTROLLER & ANALOG STICK SUPPORT
    // -------------------------------------------------------------------------
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> {
                    currentFocus?.performClick()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                    if (currentScreen == Screen.SETTINGS) {
                        currentScreen = Screen.LIBRARY
                        renderScreen()
                        return true
                    }
                }
                KeyEvent.KEYCODE_BUTTON_L1 -> {
                    if (currentScreen == Screen.LIBRARY) {
                        cyclePlatform(-1)
                        return true
                    }
                }
                KeyEvent.KEYCODE_BUTTON_R1 -> {
                    if (currentScreen == Screen.LIBRARY) {
                        cyclePlatform(1)
                        return true
                    }
                }
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_MENU -> {
                    currentFocus?.performLongClick()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_Y -> {
                    if (currentScreen == Screen.LIBRARY) {
                        rescanLibrary(showToast = true)
                        return true
                    }
                }
                KeyEvent.KEYCODE_BUTTON_SELECT -> {
                    currentScreen = if (currentScreen == Screen.SETTINGS) Screen.LIBRARY else Screen.SETTINGS
                    renderScreen()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_START -> {
                    val filtered = games.filter { activeFilter.matches(it.platform) }
                    val target = filtered.firstOrNull { it.uriString == lastFocusedGameUri }
                        ?: filtered.firstOrNull { it.uriString == store.lastPlayedUri }
                        ?: filtered.firstOrNull()
                    if (target != null && currentScreen == Screen.LIBRARY) {
                        launchGameValidated(target)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun cyclePlatform(delta: Int) {
        val values = PlatformFilter.values()
        val next = (activeFilter.ordinal + delta + values.size) % values.size
        activeFilter = values[next]
        renderScreen()
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val isJoystick = (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        if (!isJoystick || event.action != MotionEvent.ACTION_MOVE) {
            return super.onGenericMotionEvent(event)
        }
        val now = System.currentTimeMillis()
        if (now - lastAnalogMoveMs < 220L) return true

        val x = event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val moveX = if (abs(hatX) > abs(x)) hatX else x
        val moveY = if (abs(hatY) > abs(y)) hatY else y
        val threshold = 0.55f

        val dir = when {
            moveX < -threshold && abs(moveX) >= abs(moveY) -> View.FOCUS_LEFT
            moveX > threshold && abs(moveX) >= abs(moveY) -> View.FOCUS_RIGHT
            moveY < -threshold -> View.FOCUS_UP
            moveY > threshold -> View.FOCUS_DOWN
            else -> return false
        }

        val next = currentFocus?.focusSearch(dir) ?: findFirstFocusable(contentFrame)
        if (next != null) {
            next.requestFocus()
            lastAnalogMoveMs = now
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    // -------------------------------------------------------------------------
    // UI HELPERS
    // -------------------------------------------------------------------------
    private fun createButton(label: String, primary: Boolean, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            id = View.generateViewId()
            text = label
            isFocusable = true
            isClickable = true
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = UiTheme.buttonBackground(this@MainActivity, focused = false, primary = primary)
            setPadding(
                UiTheme.dp(this@MainActivity, 16),
                UiTheme.dp(this@MainActivity, 9),
                UiTheme.dp(this@MainActivity, 16),
                UiTheme.dp(this@MainActivity, 9)
            )
            setOnFocusChangeListener { v, hasFocus ->
                v.background = UiTheme.buttonBackground(this@MainActivity, focused = hasFocus, primary = primary)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeHeading(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(UiTheme.TEXT_PRIMARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = UiTheme.dp(this@MainActivity, 10)
        }
    }

    private fun makeBody(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(UiTheme.TEXT_SECONDARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        setLineSpacing(UiTheme.dp(this@MainActivity, 3).toFloat(), 1f)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = UiTheme.dp(this@MainActivity, 18)
        }
    }

    private fun makeButtonRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
    }

    private fun spaceH(dpVal: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(UiTheme.dp(this@MainActivity, dpVal), 1)
    }

    private fun findFirstFocusable(view: View): View? {
        if (view.isFocusable && view.visibility == View.VISIBLE) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findFirstFocusable(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    companion object {
        private const val REQ_PICK_BIOS = 1001
        private const val REQ_PICK_FOLDER_SETUP = 1002
        private const val REQ_PICK_FOLDER_LIBRARY = 1003
    }
}
