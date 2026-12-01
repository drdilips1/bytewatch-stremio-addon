package com.paper2audio.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Outline
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Home screen: the user's documents with thumbnails, details and progress. */
/** Longest script for Script to audio, in minutes of audio. */
private const val SCRIPT_MAX_MINUTES = 20

class LibraryActivity : Activity(), PagesHost {
    private companion object {
        const val REQ_OPEN = 1
        const val REQ_IMAGES = 2
        const val REQ_CAMERA = 3
        const val REQ_MEDIA = 4
        const val REQ_DICTATE = 5
        const val REQ_FOLDER = 6
        const val REQ_GOODREADS = 7
        val SORTS = arrayOf("Recently opened", "Recently added", "Title", "Author", "Progress")
    }

    override val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var tabBar: LinearLayout
    private lateinit var pages: FrameLayout
    private var tab = Tabs.HOME
    private val pageViews = HashMap<Int, Page>()
    private val refresh: () -> Unit = { renderMiniPlayer() }
    private val syncRefresh: () -> Unit = { reload() }
    private val thumbs = LruCache<String, Bitmap>(40)
    private var items: List<Library.Item> = emptyList()
    private var allItems: List<Library.Item> = emptyList()
    private var collection: String? = null
    /** Reading status filter (null: all). */
    private var statusFilter: Library.Status? = null
    private lateinit var grid: GridView
    private lateinit var miniProgress: ProgressBar
    private lateinit var dockLine: View
    private val gridMode get() = getSharedPreferences("p2a", MODE_PRIVATE).getBoolean("libraryGrid", true)
    private var query = ""
    /** Camera pages captured so far in the current scan. */
    private val scanPages = ArrayList<String>()
    /** The text box that dictation types into. */
    private var dictateInto: EditText? = null

    private lateinit var list: ListView
    private lateinit var emptyView: TextView
    private lateinit var summary: TextView
    private lateinit var busyBar: ProgressBar
    private lateinit var busyText: TextView
    private lateinit var miniPlayer: View
    private lateinit var miniThumb: ImageView
    private lateinit var miniTitle: TextView
    private lateinit var miniSub: TextView
    private lateinit var miniPlay: ImageButton
    private lateinit var chips: LinearLayout
    private lateinit var chipScroll: View
    private lateinit var emptyText: CharSequence
    private lateinit var updateBanner: TextView
    private val accountRefresh: () -> Unit = {
        reload()
        if (tab == Tabs.SETTINGS) pageViews[Tabs.SETTINGS]?.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)

        list = findViewById(R.id.list)
        emptyView = findViewById(R.id.emptyView)
        summary = findViewById(R.id.librarySummary)
        busyBar = findViewById(R.id.busyBar)
        busyText = findViewById(R.id.busyText)
        miniPlayer = findViewById(R.id.miniPlayer)
        miniThumb = findViewById(R.id.miniThumb)
        miniTitle = findViewById(R.id.miniTitle)
        miniSub = findViewById(R.id.miniSub)
        miniPlay = findViewById(R.id.miniPlay)
        rounded(miniThumb, 8)
        chips = findViewById(R.id.chips)
        emptyText = emptyView.text
        chipScroll = findViewById(R.id.chipScroll)
        savedInstanceState?.getStringArrayList("scanPages")?.let(scanPages::addAll)

        Speaker.init(this) {}
        Library.loadCurrentId(this)

        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> items.getOrNull(position)?.let(::open) }
        list.setOnItemLongClickListener { _, _, position, _ ->
            items.getOrNull(position)?.let(::itemMenu)
            true
        }
        grid = findViewById(R.id.grid)
        grid.adapter = gridAdapter
        grid.setOnItemClickListener { _, _, position, _ -> items.getOrNull(position)?.let(::open) }
        grid.setOnItemLongClickListener { _, _, position, _ ->
            items.getOrNull(position)?.let(::itemMenu)
            true
        }
        miniProgress = findViewById(R.id.miniProgress)
        dockLine = findViewById(R.id.dockLine)
        findViewById<TextView>(R.id.libraryTitle).typeface = Themes.titleFont(this)
        findViewById<ImageButton>(R.id.btnAdd).setOnClickListener { showAddMenu() }
        findViewById<ImageButton>(R.id.btnView).setOnClickListener {
            getSharedPreferences("p2a", MODE_PRIVATE).edit().putBoolean("libraryGrid", !gridMode).apply()
            applyFilter()
        }
        findViewById<EditText>(R.id.filter).setOnEditorActionListener { v, id, _ ->
            if (id == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH && v.text.isNotBlank()) searchInside(v.text.toString().trim())
            id == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        findViewById<Button>(R.id.btnAddFile).setOnClickListener { showAddMenu() }
        findViewById<Button>(R.id.btnScan).setOnClickListener { showScanMenu() }
        findViewById<Button>(R.id.btnAddLink).setOnClickListener { askForLink() }
        findViewById<ImageButton>(R.id.btnSort).setOnClickListener { showSort() }
        findViewById<EditText>(R.id.filter).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                applyFilter()
            }
        })
        findViewById<ImageButton>(R.id.btnVoiceStudio).setOnClickListener { startActivity(Intent(this, VoiceStudioActivity::class.java)) }
        findViewById<ImageButton>(R.id.btnTheme).setOnClickListener { Themes.showPicker(this) }
        findViewById<ImageButton>(R.id.btnSync).setOnClickListener { showAccount() }
        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener { showMenu() }
        updateBanner = findViewById(R.id.updateBanner)
        updateBanner.setOnClickListener { Updater.update(this, scope) }
        findViewById<ImageButton>(R.id.btnFind).setOnClickListener { startActivity(Intent(this, SearchActivity::class.java)) }
        miniPlayer.setOnClickListener { startActivity(Intent(this, PlayerActivity::class.java)) }
        miniPlay.setOnClickListener { Speaker.toggle() }

        tabBar = findViewById(R.id.tabBar)
        pages = findViewById(R.id.pages)
        setupTabs()
        handleIntent(intent)
        findViewById<TextView>(R.id.libraryTitle).setOnClickListener { showMenu() }
        Updater.checkOnStart(this, scope) { r ->
            updateBanner.text = "Update ready: version ${r.name}. Tap to install (your library and voices stay)."
            updateBanner.visibility = View.VISIBLE
        }
        AppLog.offerCrashReport(this)
        // New users: a short tour, once.
        LiteWelcome.showOnce(this) {}
    }

    // ---- Tabs: Home, Library, Ask AI, Discover, Settings ----

    private fun setupTabs() {
        pageViews[Tabs.HOME] = HomePage(this, this)
        pageViews[Tabs.ASK] = AskPage(this, this)
        pageViews[Tabs.DISCOVER] = DiscoverPage(this, this)
        pageViews[Tabs.SETTINGS] = SettingsPage(this, this)
        for ((_, page) in pageViews) {
            page.root.visibility = View.GONE
            pages.addView(page.root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        val d = resources.displayMetrics.density
        for (i in Tabs.LABELS.indices) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                setPadding(0, (4 * d).toInt(), 0, (2 * d).toInt())
                setOnClickListener { showTab(i) }
            }
            item.contentDescription = Tabs.LABELS[i]
            item.addView(ImageView(this).apply {
                setImageResource(Tabs.ICONS[i])
                setPadding((16 * d).toInt(), (4 * d).toInt(), (16 * d).toInt(), (4 * d).toInt())
            }, LinearLayout.LayoutParams((56 * d).toInt(), (30 * d).toInt()))
            item.addView(TextView(this).apply {
                text = Tabs.LABELS[i]
                textSize = 10.5f
                gravity = Gravity.CENTER
            })
            tabBar.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        tab = getSharedPreferences("p2a", MODE_PRIVATE).getInt("tab", Tabs.HOME)
        showTab(tab)
    }

    override fun showTab(tab: Int) {
        this.tab = tab
        getSharedPreferences("p2a", MODE_PRIVATE).edit().putInt("tab", tab).apply()
        findViewById<View>(R.id.libraryPage).visibility = if (tab == Tabs.LIBRARY) View.VISIBLE else View.GONE
        for ((i, page) in pageViews) {
            page.root.visibility = if (i == tab) View.VISIBLE else View.GONE
            if (i == tab) page.refresh()
        }
        val accent = Themes.color(this, R.attr.p2aAccent)
        val muted = Themes.color(this, R.attr.p2aMuted)
        for (i in 0 until tabBar.childCount) {
            val item = tabBar.getChildAt(i) as LinearLayout
            val on = i == tab
            val icon = item.getChildAt(0) as ImageView
            icon.imageTintList = android.content.res.ColorStateList.valueOf(if (on) accent else muted)
            icon.setBackgroundResource(if (on) R.drawable.bg_chip else 0)
            (item.getChildAt(1) as TextView).setTextColor(if (on) accent else muted)
        }
        renderMiniPlayer()
    }

    override fun openItem(item: Library.Item) = open(item)

    override fun bindCover(view: ImageView, id: String) = bindThumb(view, id)

    fun startUpdate() = Updater.update(this, scope)

    fun checkUpdates() = Updater.checkNow(this, scope)

    private fun showMenu() {
        val who = if (Account.signedIn(this)) "Signed in as ${Account.email(this) ?: "you"}" else "Sign in to sync your library"
        val options = arrayOf(
            "Account and sync\n$who",
            "Check for updates\nYou have version ${Updater.currentName(this)}",
            "Find books\nYour addons, free classics and research papers",
            "Voice studio\nVoices, cloning, full cast",
            "Theme",
            "AI settings\nGroq or Gemini (free)",
            "How Paper to Audio works\nA short tour",
            "Report a problem\nShare the app's error log",
        )
        AlertDialog.Builder(this)
            .setTitle("Paper to Audio ${Updater.currentName(this)}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showAccount()
                    1 -> Updater.checkNow(this, scope)
                    2 -> startActivity(Intent(this, SearchActivity::class.java))
                    3 -> startActivity(Intent(this, VoiceStudioActivity::class.java))
                    4 -> Themes.showPicker(this)
                    5 -> AiKeyDialog.show(this)
                    6 -> LiteWelcome.show(this)
                    else -> AppLog.showReport(this)
                }
            }
            .show()
    }

    private fun rounded(view: View, radiusDp: Int) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusDp * resources.displayMetrics.density)
            }
        }
        view.clipToOutline = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("scanPages", scanPages)
    }

    private fun sortIndex() = getSharedPreferences("p2a", MODE_PRIVATE).getInt("librarySort", 0)

    /** Applies the search text, collection and sort order to the library. */
    private fun applyFilter() {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        val filtered = allItems.filter { item ->
            (collection == null || item.collection == collection) &&
                (statusFilter == null || Library.status(this, item) == statusFilter) &&
                words.all { w ->
                    listOfNotNull(item.title, item.author, item.sourceName, item.collection, item.description)
                        .any { it.lowercase().contains(w) }
                }
        }
        items = when (sortIndex()) {
            1 -> filtered.sortedByDescending { it.added }
            2 -> filtered.sortedBy { it.title.lowercase() }
            3 -> filtered.sortedBy { (it.author ?: "\uFFFF").lowercase() }
            4 -> filtered.sortedByDescending { Library.progress(this, it) }
            else -> filtered.sortedByDescending { it.opened }
        }
        adapter.notifyDataSetChanged()
        gridAdapter.notifyDataSetChanged()
        grid.visibility = if (gridMode) View.VISIBLE else View.GONE
        list.visibility = if (gridMode) View.GONE else View.VISIBLE
        findViewById<ImageButton>(R.id.btnView).setImageResource(if (gridMode) R.drawable.ic_list else R.drawable.ic_grid)
        emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        emptyView.text = if (allItems.isEmpty()) emptyText else "Nothing matches."
    }

    private fun renderChips() {
        val names = Library.collections(this)
        if (collection != null && collection !in names) collection = null
        chipScroll.visibility = if (allItems.isEmpty()) View.GONE else View.VISIBLE
        chips.removeAllViews()
        val d = resources.displayMetrics.density
        // Reading status first: All, Reading, Not started, Want to read, Finished, Didn't finish.
        for (st in listOf<Library.Status?>(null) + Library.Status.entries) {
            val on = st == statusFilter && collection == null
            chips.addView(TextView(this).apply {
                text = st?.label ?: "All"
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
                setBackgroundResource(if (on) R.drawable.bg_chip_on else R.drawable.bg_chip)
                setTextColor(Themes.color(this@LibraryActivity, if (on) R.attr.p2aOnAccent else R.attr.p2aText))
                setOnClickListener {
                    statusFilter = st
                    collection = null
                    renderChips()
                    applyFilter()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (8 * d).toInt()
            })
        }
        // Then collections.
        for (name in names) {
            val on = name == collection
            chips.addView(TextView(this).apply {
                text = "📁 $name"
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
                setBackgroundResource(if (on) R.drawable.bg_chip_on else R.drawable.bg_chip)
                setTextColor(Themes.color(this@LibraryActivity, if (on) R.attr.p2aOnAccent else R.attr.p2aText))
                setOnClickListener {
                    collection = if (collection == name) null else name
                    statusFilter = null
                    renderChips()
                    applyFilter()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (8 * d).toInt()
            })
        }
    }

    private fun showSort() {
        AlertDialog.Builder(this)
            .setTitle("Sort by")
            .setSingleChoiceItems(SORTS, sortIndex()) { dialog, which ->
                getSharedPreferences("p2a", MODE_PRIVATE).edit().putInt("librarySort", which).apply()
                applyFilter()
                dialog.dismiss()
            }
            .show()
    }

    private fun reload() {
        allItems = Library.items(this)
        renderChips()
        applyFilter()
        val count = when (allItems.size) {
            0 -> "Papers and books to listen to"
            1 -> "1 document"
            else -> "${allItems.size} documents"
        }
        summary.text = when {
            Account.signedIn(this) -> "$count · ${accountLabel()}"
            DriveSync.enabled(this) -> "$count · ${syncLabel()}"
            else -> count
        }
        renderMiniPlayer()
    }

    private fun renderMiniPlayer() {
        if (!::miniProgress.isInitialized) return
        val doc = Speaker.doc
        val show = doc != null && tab != Tabs.HOME
        miniPlayer.visibility = if (show) View.VISIBLE else View.GONE
        miniProgress.visibility = miniPlayer.visibility
        dockLine.visibility = miniPlayer.visibility
        if (tab == Tabs.HOME) pageViews[Tabs.HOME]?.let { (it as? HomePage)?.updatePlaying() }
        if (doc == null || !show) return
        miniProgress.progress = if (doc.paragraphs.size > 1) Speaker.index * 100 / (doc.paragraphs.size - 1) else 0
        miniTitle.text = doc.title
        val chapter = doc.chapterAt(Speaker.index)?.title
        val pct = if (doc.paragraphs.size > 1) Speaker.index * 100 / (doc.paragraphs.size - 1) else 0
        miniSub.text = listOfNotNull(if (Speaker.playing) "Playing" else "Paused", chapter, "$pct%").joinToString(" · ")
        miniPlay.setImageResource(if (Speaker.playing) R.drawable.ic_pause else R.drawable.ic_play)
        bindThumb(miniThumb, doc.key)
    }

    private fun setBusy(text: String?) {
        busyBar.visibility = if (text != null) View.VISIBLE else View.GONE
        busyText.visibility = busyBar.visibility
        busyText.text = text ?: ""
    }

    private fun toast(msg: String) {
        AppLog.i("Library", msg)
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    // ---- Account (email and password, or Google) ----

    private fun ago(at: Long): String {
        if (at == 0L) return "Not synced yet"
        val minutes = (System.currentTimeMillis() - at) / 60_000
        return when {
            minutes < 1 -> "Synced just now"
            minutes < 60 -> "Synced $minutes min ago"
            minutes < 48 * 60 -> "Synced ${minutes / 60} h ago"
            else -> "Synced ${minutes / (24 * 60)} days ago"
        }
    }

    private fun accountLabel(): String = Account.status ?: ago(Account.lastSync(this))

    override fun showAccount() {
        if (Account.signedIn(this)) {
            val d = resources.displayMetrics.density
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((22 * d).toInt(), (8 * d).toInt(), (22 * d).toInt(), 0)
            }
            box.addView(TextView(this).apply {
                text = "Signed in as ${Account.email(this@LibraryActivity) ?: "you"}\n${accountLabel()}\n\n" +
                    "Your library, listening positions, bookmarks, collections and voice settings sync with your other " +
                    "devices (and the same account works in Inkwell). Documents added from a link, Find or an addon " +
                    "download again on your other devices by themselves."
                textSize = 14f
            })
            box.addView(Button(this, null, 0, R.style.P2A_Button_Text).apply {
                text = if (DriveSync.enabled(this@LibraryActivity)) "Google Drive file backup: on" else "Also copy files you added from this phone (Google Drive)…"
                setOnClickListener { showSync() }
            })
            AlertDialog.Builder(this)
                .setTitle("Account")
                .setView(box)
                .setPositiveButton("Sync now") { _, _ -> Account.request(this) }
                .setNeutralButton("Sign out") { _, _ ->
                    Account.signOut(this)
                    reload()
                }
                .setNegativeButton("Close", null)
                .show()
            return
        }
        val d = resources.displayMetrics.density
        val email = EditText(this).apply {
            hint = "Email"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setText(Account.email(this@LibraryActivity).orEmpty())
        }
        val password = EditText(this).apply {
            hint = "Password"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val note = TextView(this).apply {
            text = "One account keeps your library, listening positions and voice settings the same on all your " +
                "devices. Already use Inkwell? Sign in with the same email and password."
            textSize = 13.5f
        }
        val status = TextView(this).apply {
            textSize = 13.5f
            visibility = View.GONE
            setTextColor(Themes.color(this@LibraryActivity, R.attr.p2aAccent))
        }
        val google = Button(this, null, 0, R.style.P2A_Button_Soft).apply {
            text = "Continue with Google"
            visibility = View.GONE
            setOnClickListener {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Account.googleUrl()))) }
                    .onFailure { toast("No browser found") }
            }
        }
        val forgot = Button(this, null, 0, R.style.P2A_Button_Text).apply { text = "Forgot password?" }
        val drive = Button(this, null, 0, R.style.P2A_Button_Text).apply { text = "Google Drive backup instead…" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((22 * d).toInt(), (8 * d).toInt(), (22 * d).toInt(), 0)
            addView(note)
            addView(email)
            addView(password)
            addView(status)
            addView(google, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (8 * d).toInt()
            })
            addView(forgot)
            addView(drive)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Sign in")
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton("Sign in", null)
            .setNeutralButton("Create account", null)
            .setNegativeButton("Cancel", null)
            .show()
        scope.launch {
            if (withContext(Dispatchers.IO) { Account.googleAvailable() }) google.visibility = View.VISIBLE
        }
        fun attempt(label: String, work: () -> String) {
            val e = email.text.toString().trim()
            if (!e.contains('@')) {
                status.text = "Enter your email address"
                status.visibility = View.VISIBLE
                return
            }
            status.text = label
            status.visibility = View.VISIBLE
            scope.launch {
                try {
                    val msg = withContext(Dispatchers.IO) { work() }
                    if (Account.signedIn(this@LibraryActivity)) {
                        dialog.dismiss()
                        toast(msg)
                        reload()
                    } else {
                        status.text = msg
                    }
                } catch (ex: Exception) {
                    status.text = ex.message ?: "Couldn't reach the account server. Check your internet."
                }
            }
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            attempt("Signing in…") { Account.signIn(this, email.text.toString(), password.text.toString()) }
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            attempt("Creating your account…") { Account.signUp(this, email.text.toString(), password.text.toString()) }
        }
        forgot.setOnClickListener { attempt("Sending…") { Account.resetPassword(email.text.toString()) } }
        drive.setOnClickListener {
            dialog.dismiss()
            showSync()
        }
    }

    // ---- Google Drive sync ----

    private fun syncLabel(): String {
        DriveSync.status?.let { if (DriveSync.running || it.startsWith("Sync failed") || DriveSync.needsSignIn) return it }
        val at = DriveSync.lastSync(this)
        if (at == 0L) return "Not synced yet"
        val minutes = (System.currentTimeMillis() - at) / 60_000
        return when {
            minutes < 1 -> "Synced just now"
            minutes < 60 -> "Synced $minutes min ago"
            minutes < 48 * 60 -> "Synced ${minutes / 60} h ago"
            else -> "Synced ${minutes / (24 * 60)} days ago"
        }
    }

    private fun signIn() {
        GoogleAuth.signIn(
            this,
            onToken = { DriveSync.enable(this, it) },
            onError = { AlertDialog.Builder(this).setTitle("Sign-in failed").setMessage(it).setPositiveButton("OK", null).show() },
        )
    }

    private fun showSync() {
        if (!DriveSync.enabled(this)) {
            AlertDialog.Builder(this)
                .setTitle("Google Drive backup")
                .setMessage(
                    "Sign in with Google to keep your library, reading positions and deletions " +
                        "the same on all your devices.\n\nFiles are stored in a private app folder in your " +
                        "own Google Drive (it uses your Drive storage). The app can't see anything else in your Drive."
                )
                .setPositiveButton("Sign in with Google") { _, _ -> signIn() }
                .setNegativeButton("Not now", null)
                .show()
            return
        }
        val who = DriveSync.email(this)?.let { "Signed in as $it\n" } ?: ""
        val builder = AlertDialog.Builder(this)
            .setTitle("Google Drive sync")
            .setMessage("$who${syncLabel()}\n\nSyncs automatically when you open the app, add or remove documents, and leave the player.")
            .setNeutralButton("Turn off") { _, _ ->
                DriveSync.disable(this)
                reload()
            }
            .setNegativeButton("Close", null)
        if (DriveSync.needsSignIn) {
            builder.setPositiveButton("Sign in again") { _, _ -> signIn() }
        } else {
            builder.setPositiveButton("Sync now") { _, _ -> DriveSync.request(this) }
        }
        builder.show()
    }

    // ---- Opening and importing ----

    private fun openPlayer() = startActivity(Intent(this, PlayerActivity::class.java))

    private fun open(item: Library.Item) {
        if (Speaker.doc?.key == item.id) {
            openPlayer()
            return
        }
        setBusy("Opening ${item.title}…")
        scope.launch {
            try {
                val doc = withContext(Dispatchers.Default) { Opener.parse(this@LibraryActivity, item) }
                withContext(Dispatchers.IO) { Library.opened(this@LibraryActivity, item, doc) }
                Speaker.load(doc)
                openPlayer()
            } catch (e: Exception) {
                AppLog.e("Open", "Couldn't open ${item.kind}", e)
                toast(e.message ?: "Could not read that file")
            } finally {
                setBusy(null)
                reload()
            }
        }
    }

    private fun import(label: String, after: (Library.Item) -> Unit = {}, url: String? = null, ready: (Doc) -> Unit = {}, fetch: (progress: (String) -> Unit) -> Loader.Source) {
        setBusy(label)
        val progress: (String) -> Unit = { text -> runOnUiThread { setBusy(text) } }
        scope.launch {
            try {
                val (item, doc) = withContext(Dispatchers.IO) {
                    Opener.import(this@LibraryActivity, { fetch(progress) }, progress, url, checkDuplicate = true).also { after(it.first) }
                }
                thumbs.remove(item.id)
                withContext(Dispatchers.IO) { Library.opened(this@LibraryActivity, item, doc) }
                Speaker.load(doc)
                reload()
                DriveSync.request(this@LibraryActivity)
                openPlayer()
                ready(doc)
            } catch (d: Opener.Duplicate) {
                AlertDialog.Builder(this@LibraryActivity)
                    .setTitle("Already in your library")
                    .setMessage("“${d.existing.title}” is already in your library. Open that copy, or add this one too?")
                    .setPositiveButton("Open it") { _, _ ->
                        d.src.file.delete()
                        open(d.existing)
                    }
                    .setNeutralButton("Add anyway") { _, _ ->
                        scope.launch {
                            val (item, doc) = withContext(Dispatchers.IO) { Opener.addParsed(this@LibraryActivity, d.src, d.doc, d.url).also { after(it.first) } }
                            withContext(Dispatchers.IO) { Library.opened(this@LibraryActivity, item, doc) }
                            Speaker.load(doc)
                            reload()
                            DriveSync.request(this@LibraryActivity)
                            openPlayer()
                        }
                    }
                    .setNegativeButton("Cancel") { _, _ -> d.src.file.delete() }
                    .show()
            } catch (e: Exception) {
                AppLog.e("Import", label, e)
                toast(e.message ?: "Could not open that")
            } finally {
                setBusy(null)
            }
        }
    }

    private fun importUri(uri: Uri) {
        val type = contentResolver.getType(uri).orEmpty()
        val name = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        when {
            type.startsWith("image/") -> importImages(listOf(uri))
            // A comic (CBZ): its pages are read with text recognition, like photos.
            Formats.isComic(this, uri, name) -> scope.launch {
                setBusy("Opening the comic…")
                val pages = runCatching { withContext(Dispatchers.IO) { Formats.comicPages(this@LibraryActivity, uri) } }
                setBusy(null)
                pages.onSuccess { importImages(it) }.onFailure { toast(it.message ?: "Could not open that comic") }
            }
            type.startsWith("audio/") || type.startsWith("video/") -> GeminiKeyDialog.withKey(this) { transcribe(uri) }
            else -> import("Adding to library…") { Loader.importUri(this, uri) }
        }
    }

    private fun fetch(text: String) {
        if (text.isBlank()) return
        // An arXiv ID is remembered as its PDF link, so other devices can fetch it too.
        val link = text.trim().let { t -> Metadata.ARXIV_ID.find(t)?.let { "https://arxiv.org/pdf/${it.groupValues[1]}" } ?: t }
        import("Downloading…", url = link) { progress -> Loader.download(this, text, progress) }
    }

    /** Recognizes the text in photos, screenshots or camera pages and adds it as one document. */
    private fun importImages(uris: List<Uri>, cleanup: () -> Unit = {}) {
        if (uris.isEmpty()) return
        val first = uris.first()
        import(
            "Reading text from ${if (uris.size == 1) "the image" else "${uris.size} images"}…",
            after = { item ->
                runCatching {
                    contentResolver.openInputStream(first)?.use { it.readBytes() }
                        ?.let { Thumbs.fromBytes(it, Library.thumb(this, item.id)) }
                }
                cleanup()
            },
        ) { progress ->
            val text = try {
                Ocr.images(this, uris, progress)
            } catch (e: Exception) {
                cleanup()
                throw e
            }
            if (text.isBlank()) {
                cleanup()
                error("No text found in ${if (uris.size == 1) "that image" else "those images"}.")
            }
            Loader.storeText(this, titleFrom(text, "Scan " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date())), text)
        }
    }

    /** A short title from the first line of [text]. */
    private fun titleFrom(text: String, fallback: String): String {
        val line = text.lineSequence().map { it.trim() }.firstOrNull { it.count(Char::isLetter) >= 3 } ?: return fallback
        return if (line.length <= 60) line else line.take(57).substringBeforeLast(' ') + "…"
    }

    override fun showAddMenu() {
        LiteSheet(this, "Add to library", "Books, papers, articles, scans and more")
            .row(R.drawable.ic_search, "Find a book", "Your addons, free classics and research papers") {
                startActivity(Intent(this, SearchActivity::class.java))
            }
            .section("From this phone")
            .row(R.drawable.ic_doc, "Document file", "PDF, EPUB, Kindle (MOBI, AZW3), FB2, Word, PowerPoint, comics (CBZ), Markdown, text") { openPicker() }
            .row(R.drawable.ic_folder, "A whole folder", "Adds every book and document in it") { pickFolder() }
            .row(R.drawable.ic_image, "Photos or screenshots", "Reads the text in the images") { pickImages() }
            .row(R.drawable.ic_headphones, "Audio or video → text", "Lectures, podcasts, interviews, voice notes (Gemini)") {
                GeminiKeyDialog.withKey(this) { pickMedia() }
            }
            .section("Other ways")
            .row(R.drawable.ic_link, "Link or arXiv ID", "Web article, YouTube, or a link to a file") { askForLink() }
            .row(R.drawable.ic_camera, "Scan pages with the camera") {
                clearScan()
                takePhoto()
            }
            .row(R.drawable.ic_paste, "Paste text") { askForText() }
            .row(R.drawable.ic_headphones, "Script to audio", "Paste a script up to $SCRIPT_MAX_MINUTES minutes, listen, and download the audio") { askForScript() }
            .row(R.drawable.ic_mic, "Dictate", "Speak, and it's typed for you") { askForText(dictate = true) }
            .show()
    }

    private fun showScanMenu() {
        AlertDialog.Builder(this)
            .setTitle("Scan printed pages")
            .setItems(arrayOf("Take photos with the camera", "Choose photos or screenshots")) { _, which ->
                if (which == 0) {
                    clearScan()
                    takePhoto()
                } else {
                    pickImages()
                }
            }
            .show()
    }

    private fun pickImages() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        @Suppress("DEPRECATION")
        startActivityForResult(Intent.createChooser(intent, "Choose images"), REQ_IMAGES)
    }

    private fun scanDir() = File(cacheDir, "scan").apply { mkdirs() }

    private fun clearScan() {
        scanPages.clear()
        scanDir().listFiles()?.forEach { it.delete() }
    }

    private fun takePhoto() {
        val file = File(scanDir(), "page-${scanPages.size + 1}-${System.currentTimeMillis()}.jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", file)
        val intent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
            .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri("page", uri)
        scanPages += file.path
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_CAMERA)
        } catch (e: Exception) {
            scanPages.removeAt(scanPages.lastIndex)
            toast("No camera app found")
        }
    }

    private fun afterPhoto(ok: Boolean) {
        val last = scanPages.lastOrNull()?.let(::File)
        if (!ok || last == null || !last.exists() || last.length() == 0L) {
            if (scanPages.isNotEmpty()) scanPages.removeAt(scanPages.lastIndex)
            last?.delete()
        }
        if (scanPages.isEmpty()) return
        val n = scanPages.size
        AlertDialog.Builder(this)
            .setTitle(if (n == 1) "1 page scanned" else "$n pages scanned")
            .setMessage("Scan another page, or read the text of the pages you have.")
            .setCancelable(false)
            .setPositiveButton("Done") { _, _ -> finishScan() }
            .setNeutralButton("Next page") { _, _ -> takePhoto() }
            .setNegativeButton("Discard") { _, _ -> clearScan() }
            .show()
    }

    private fun finishScan() {
        val uris = scanPages.map { Uri.fromFile(File(it)) }
        scanPages.clear()
        importImages(uris) { scanDir().listFiles()?.forEach { it.delete() } }
    }

    private fun pickMedia() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*"))
        @Suppress("DEPRECATION")
        startActivityForResult(Intent.createChooser(intent, "Choose a recording"), REQ_MEDIA)
    }

    /** Transcribes a recording with Gemini and adds the text to the library. */
    private fun transcribe(uri: Uri) {
        var name = "Recording"
        runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0)
            }
        }
        val title = name.substringBeforeLast('.').ifBlank { "Recording" }
        import("Getting the recording ready…") { progress ->
            val text = Ai.transcribe(this, uri, name, progress)
            if (text.isBlank()) error("No speech was found in that recording.")
            Loader.storeText(this, "$title (transcript)", text)
        }
    }

    private fun dictate(into: EditText) {
        dictateInto = into
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Speak now")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_DICTATE)
        } catch (e: android.content.ActivityNotFoundException) {
            toast("This phone has no speech recognition. Install or enable Google voice typing.")
        }
    }

    private fun askForText(dictate: Boolean = false) {
        val d = resources.displayMetrics.density
        val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val title = EditText(this).apply {
            hint = "Title (optional)"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val body = EditText(this).apply {
            hint = "Paste or type the text to listen to"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 4
            maxLines = 10
            gravity = Gravity.TOP or Gravity.START
            if (clip.length > 40) setText(clip)
        }
        if (dictate) body.setText("")
        val mic = Button(this, null, 0, R.style.P2A_Button_Text).apply {
            text = "Dictate"
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_mic, 0, 0, 0)
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(Themes.color(this@LibraryActivity, R.attr.p2aAccent))
            setOnClickListener { dictate(body) }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0)
            addView(title)
            addView(body)
            addView(mic)
        }
        if (dictate) dictate(body)
        AlertDialog.Builder(this)
            .setTitle("Paste text")
            .setView(box)
            .setPositiveButton("Add") { _, _ -> addText(body.text.toString(), title.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Script to audio: paste a script (up to [SCRIPT_MAX_MINUTES] minutes of audio), then Listen (opens it and
     * reads it) or Download (saves it as one audio file in Downloads, the player showing the progress). The
     * script is kept in the library like pasted text.
     */
    private fun askForScript() {
        val d = resources.displayMetrics.density
        val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val title = EditText(this).apply {
            hint = "Title (optional)"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val body = EditText(this).apply {
            hint = "Paste or type the script"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 5
            maxLines = 12
            gravity = Gravity.TOP or Gravity.START
            if (clip.length > 40) setText(clip)
        }
        val info = TextView(this).apply { setPadding(0, (8 * d).toInt(), 0, 0) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0)
            addView(title)
            addView(body)
            addView(info)
        }
        val voice = VoicePicker.label(Speaker.voiceId).substringBefore(" · ")
        fun minutes(): Float = body.text.trim().split(Regex("""\s+""")).count { it.isNotEmpty() } / (160f * Speaker.renderSpeed)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Script to audio")
            .setView(box)
            .setPositiveButton("Listen") { _, _ -> addScript(body.text.toString(), title.text.toString(), download = false) }
            .setNeutralButton("Download") { _, _ -> addScript(body.text.toString(), title.text.toString(), download = true) }
            .setNegativeButton("Cancel", null)
            .show()
        fun update() {
            val m = minutes()
            val ok = body.text.isNotBlank() && m <= SCRIPT_MAX_MINUTES
            info.text = when {
                body.text.isBlank() -> "Up to $SCRIPT_MAX_MINUTES minutes of audio · read by $voice"
                !ok -> "About ${m.toInt()} minutes: too long for a script (up to $SCRIPT_MAX_MINUTES). Shorten it, or use Paste text and Make an audiobook."
                else -> "About ${maxOf(1, Math.round(m))} min of audio · read by $voice · saved in Downloads"
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = ok
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = ok
        }
        body.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = update()
        })
        update()
    }

    private fun addScript(text: String, title: String, download: Boolean) {
        if (text.isBlank()) return
        import("Adding the script…", ready = { doc ->
            if (download) {
                Speaker.missingPack()?.let { p ->
                    Toast.makeText(this, "Download the ${p.title} first (Voice), or choose another voice.", Toast.LENGTH_LONG).show()
                    return@import
                }
                Exporter.start(this, doc, Speaker.voicing(doc), Speaker.renderSpeed)
                Toast.makeText(this, "Making the audio file… it will be in Downloads", Toast.LENGTH_LONG).show()
            } else Speaker.play()
        }) { Loader.storeText(this, title.trim().ifBlank { titleFrom(text, "Script") }, text) }
    }

    private fun addText(text: String, title: String = "") {
        if (text.isBlank()) return
        import("Adding to library…") { Loader.storeText(this, title.trim().ifBlank { titleFrom(text, "Pasted text") }, text) }
    }

    private fun itemMenu(item: Library.Item) {
        val where = item.collection ?: "Not in a collection"
        val status = Library.status(this, item).label
        LiteSheet(this, item.title, item.author)
            .row(R.drawable.ic_play, "Open and listen") { open(item) }
            .section("Organize")
            .row(R.drawable.ic_check, "Reading status", status) { chooseStatus(item) }
            .row(R.drawable.ic_folder, "Move to collection", where) { chooseCollection(item) }
            .row(R.drawable.ic_sparkle, "Your rating", if (item.myRating > 0) "★".repeat(item.myRating) else "Not rated yet") { chooseMyRating(item) }
            .row(R.drawable.ic_explore, "Open on Goodreads", item.ratingSource?.let { "Readers' rating ★ %.1f (%s)".format(item.rating, it) }) {
                Ratings.openOnGoodreads(this, item.title, item.author)
            }
            .section("Share")
            .row(R.drawable.ic_send, "Send to Kindle", "By email to your Kindle, or with the Kindle app") { Sharing.sendToKindle(this, scope, item) }
            .row(R.drawable.ic_doc, "Share the file", "The book itself, to another app") { Sharing.shareFile(this, scope, item) }
            .row(R.drawable.ic_save, "Export highlights and notes", "As a Markdown note, with the passages") { Sharing.exportNotes(this, scope, item) }
            .section("")
            .row(R.drawable.ic_delete, "Remove from library") { confirmRemove(item) }
            .show()
    }

    private fun chooseMyRating(item: Library.Item) {
        val labels = arrayOf("★", "★★", "★★★", "★★★★", "★★★★★", "No rating")
        AlertDialog.Builder(this)
            .setTitle("Your rating")
            .setSingleChoiceItems(labels, if (item.myRating in 1..5) item.myRating - 1 else 5) { d, which ->
                d.dismiss()
                Library.setRating(this, item, 0f, 0, "", if (which < 5) which + 1 else 0)
                reload()
                DriveSync.request(this)
            }
            .show()
    }

    // ---- Goodreads ----

    fun importGoodreads() = Ratings.explainImport(this) {
        @Suppress("DEPRECATION")
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")),
            REQ_GOODREADS,
        )
    }

    private fun importGoodreadsFile(uri: Uri) {
        setBusy("Reading your Goodreads library…")
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) {
                    val csv = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("Could not open the file")
                    Ratings.importGoodreads(this@LibraryActivity, csv)
                }
                reload()
                pageViews[tab]?.refresh()
                DriveSync.request(this@LibraryActivity)
                AlertDialog.Builder(this@LibraryActivity)
                    .setTitle("Goodreads imported")
                    .setMessage(
                        "${r.total} books in your Goodreads library.\n\n" +
                            "${r.matched} of them are here: they now show Goodreads' rating, your stars and your shelf.\n\n" +
                            "${r.wantToRead} you want to read aren't here yet: find them in Discover."
                    )
                    .setPositiveButton("OK", null)
                    .show()
            } catch (e: Exception) {
                AppLog.e("Goodreads", "Import failed", e)
                toast(e.message ?: "Couldn't read that file")
            } finally {
                setBusy(null)
            }
        }
    }

    private fun chooseStatus(item: Library.Item) {
        val statuses = Library.Status.entries
        val labels = statuses.map { it.label }.toTypedArray() + "Automatic (from how far you've listened)"
        val current = statuses.indexOfFirst { it.key == item.status }.let { if (it < 0) labels.lastIndex else it }
        AlertDialog.Builder(this)
            .setTitle("Reading status")
            .setSingleChoiceItems(labels, current) { d, which ->
                d.dismiss()
                Library.setStatus(this, item, statuses.getOrNull(which))
                reload()
                DriveSync.request(this)
            }
            .show()
    }

    // ---- A whole folder ----

    private fun pickFolder() {
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_FOLDER)
    }

    private val BOOK_FILE = Regex("""\.(pdf|epub|mobi|azw3?|fb2|docx|pptx|md|markdown|txt|html?|cbz)$""", RegexOption.IGNORE_CASE)

    /** The documents in a folder (and its subfolders), as (name, uri). */
    private fun filesIn(tree: Uri): List<Pair<String, Uri>> {
        val found = ArrayList<Pair<String, Uri>>()
        val pending = ArrayDeque(listOf(android.provider.DocumentsContract.getTreeDocumentId(tree)))
        while (pending.isNotEmpty() && found.size < 500) {
            val parent = pending.removeFirst()
            val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            contentResolver.query(
                children,
                arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    if (c.getString(2) == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) pending.add(id)
                    else if (BOOK_FILE.containsMatchIn(name)) found += name to android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)
                }
            }
        }
        return found.sortedBy { it.first.lowercase() }
    }

    /** Adds every document in a folder, one after another, skipping ones already in the library. */
    private fun importFolder(tree: Uri) {
        scope.launch {
            val files = try {
                withContext(Dispatchers.IO) { filesIn(tree) }
            } catch (e: Exception) {
                toast(e.message ?: "Couldn't read that folder")
                return@launch
            }
            if (files.isEmpty()) {
                toast("No books or documents found in that folder")
                return@launch
            }
            var added = 0
            var skipped = 0
            var failed = 0
            for ((i, f) in files.withIndex()) {
                val (name, uri) = f
                setBusy("Adding ${i + 1} of ${files.size}: $name")
                try {
                    withContext(Dispatchers.IO) {
                        if (Formats.isComic(this@LibraryActivity, uri, name)) {
                            val pages = Formats.comicPages(this@LibraryActivity, uri)
                            val text = Ocr.images(this@LibraryActivity, pages) {}
                            if (text.isBlank()) error("no text")
                            Opener.import(this@LibraryActivity, { Loader.storeText(this@LibraryActivity, name.substringBeforeLast('.'), text) }, checkDuplicate = true)
                        } else {
                            Opener.import(this@LibraryActivity, { Loader.importUri(this@LibraryActivity, uri) }, checkDuplicate = true)
                        }
                    }
                    added++
                } catch (d: Opener.Duplicate) {
                    d.src.file.delete()
                    skipped++
                } catch (e: Exception) {
                    AppLog.e("Import", "Folder: $name", e)
                    failed++
                }
                reload()
            }
            setBusy(null)
            DriveSync.request(this@LibraryActivity)
            toast(
                listOfNotNull(
                    "Added $added",
                    if (skipped > 0) "$skipped already in your library" else null,
                    if (failed > 0) "$failed couldn't be read" else null,
                ).joinToString(" · ")
            )
        }
    }

    // ---- Search inside every book ----

    /** Finds [query] in the text of every document in the library, and lists the passages. */
    private fun searchInside(query: String) {
        val all = Library.items(this)
        if (all.isEmpty()) return
        val words = query.lowercase().split(Regex("""\s+""")).filter { it.length > 1 }
        if (words.isEmpty()) return
        class Hit(val item: Library.Item, val index: Int, val text: String)
        val hits = ArrayList<Hit>()
        var job: kotlinx.coroutines.Job? = null
        val dialog = AlertDialog.Builder(this)
            .setTitle("Searching inside your books…")
            .setMessage("Looking for “$query”")
            .setNegativeButton("Stop") { _, _ -> job?.cancel() }
            .show()
        job = scope.launch {
            for ((n, item) in all.withIndex()) {
                dialog.setMessage("Looking for “$query” · ${n + 1} of ${all.size}: ${item.title}")
                val found = withContext(Dispatchers.Default) {
                    runCatching {
                        if (!Library.hasFile(this@LibraryActivity, item)) return@runCatching emptyList<Hit>()
                        val doc = Speaker.doc?.takeIf { it.key == item.id } ?: Opener.parse(this@LibraryActivity, item)
                        doc.paragraphs.withIndex()
                            .filter { (_, p) -> p.lowercase().let { t -> words.all { it in t } } }
                            .take(20)
                            .map { (i, p) -> Hit(item, i, p) }
                    }.getOrDefault(emptyList())
                }
                hits += found
            }
            dialog.dismiss()
            if (hits.isEmpty()) {
                toast("“$query” isn't in any of your books")
                return@launch
            }
            fun snippet(t: String): String {
                val at = t.lowercase().indexOf(words.first()).coerceAtLeast(0)
                val from = (at - 60).coerceAtLeast(0)
                return (if (from > 0) "…" else "") + t.substring(from, (at + 140).coerceAtMost(t.length)).trim() + if (at + 140 < t.length) "…" else ""
            }
            AlertDialog.Builder(this@LibraryActivity)
                .setTitle("“$query” · ${hits.size} passage${if (hits.size == 1) "" else "s"}")
                .setItems(hits.map { "${it.item.title}\n${snippet(it.text)}" }.toTypedArray()) { _, which ->
                    val h = hits[which]
                    getSharedPreferences("p2a", MODE_PRIVATE).edit().putInt("pos:${h.item.id}", h.index).apply()
                    if (Speaker.doc?.key == h.item.id) Speaker.seek(h.index)
                    open(h.item)
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    private fun chooseCollection(item: Library.Item) {
        val names = Library.collections(this)
        val options = names.toTypedArray() + "New collection…" + "No collection"
        AlertDialog.Builder(this)
            .setTitle("Move to collection")
            .setItems(options) { _, which ->
                when {
                    which < names.size -> moveTo(item, names[which])
                    which == names.size -> newCollection(item)
                    else -> moveTo(item, null)
                }
            }
            .show()
    }

    private fun newCollection(item: Library.Item) {
        val input = EditText(this).apply {
            hint = "e.g. Sleep research, Novels"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val box = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("New collection")
            .setView(box)
            .setPositiveButton("Create") { _, _ -> moveTo(item, input.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun moveTo(item: Library.Item, name: String?) {
        Library.setCollection(this, item, name)
        reload()
        DriveSync.request(this)
        scope.launch {
            if (withContext(Dispatchers.IO) { Ratings.refresh(this@LibraryActivity) }) {
                reload()
                pageViews[tab]?.refresh()
            }
        }
    }

    private fun askForLink() {
        val input = EditText(this).apply {
            hint = "1706.03762 or https://…/paper.pdf"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
        }
        val box = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Add from a link")
            .setMessage("Enter an arXiv ID, a web article or YouTube link, or a link to a PDF, EPUB, Word or PowerPoint file.")
            .setView(box)
            .setPositiveButton("Add") { _, _ -> fetch(input.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmRemove(item: Library.Item) {
        AlertDialog.Builder(this)
            .setTitle("Remove from library?")
            .setMessage("“${item.title}” and its listening position will be deleted from this phone.")
            .setPositiveButton("Remove") { _, _ ->
                if (Speaker.doc?.key == item.id) Speaker.pause()
                Library.remove(this, item)
                thumbs.remove(item.id)
                reload()
                DriveSync.request(this)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "application/pdf", "application/epub+zip", "text/plain", "text/markdown", "text/html",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                    "application/octet-stream", "application/x-mobipocket-ebook", "application/vnd.amazon.ebook",
                    "application/x-fictionbook+xml", "application/vnd.comicbook+zip", "application/x-cbz", "application/zip",
                ),
            )
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_OPEN)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_OPEN && resultCode == RESULT_OK) data?.data?.let(::importUri)
        if (requestCode == REQ_FOLDER && resultCode == RESULT_OK) data?.data?.let(::importFolder)
        if (requestCode == REQ_GOODREADS && resultCode == RESULT_OK) data?.data?.let(::importGoodreadsFile)
        if (requestCode == REQ_IMAGES && resultCode == RESULT_OK && data != null) {
            val clip = data.clipData
            val uris = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri } else listOfNotNull(data.data)
            importImages(uris)
        }
        if (requestCode == REQ_CAMERA) afterPhoto(resultCode == RESULT_OK)
        if (requestCode == REQ_MEDIA && resultCode == RESULT_OK) data?.data?.let(::transcribe)
        if (requestCode == REQ_DICTATE && resultCode == RESULT_OK) {
            val said = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            dictateInto?.let { box ->
                if (!said.isNullOrBlank()) {
                    val before = box.text.toString().trimEnd()
                    val sentence = said.replaceFirstChar { it.uppercase() }.let { if (it.last() in ".!?") it else "$it." }
                    box.setText(if (before.isEmpty()) sentence else "$before $sentence")
                    box.setSelection(box.text.length)
                }
            }
        }
        if (requestCode == GoogleAuth.REQ_AUTH) {
            val token = if (resultCode == RESULT_OK) GoogleAuth.tokenFromResult(this, data) else null
            if (token != null) DriveSync.enable(this, token) else toast("Google sign-in was cancelled")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.data
        if (data?.scheme == "paper2audio") {
            scope.launch {
                try {
                    toast(withContext(Dispatchers.IO) { Account.handleRedirect(this@LibraryActivity, data) })
                    reload()
                } catch (e: Exception) {
                    toast(e.message ?: "Google sign-in failed")
                }
            }
            return
        }
        when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data?.let(::importUri)
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val link = text?.let { Regex("""https?://\S+""").find(it)?.value }
                when {
                    stream != null -> importUri(stream)
                    link != null && text!!.length < link.length + 200 -> fetch(link)
                    text != null -> addText(text, intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty())
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val streams = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                importImages(streams)
            }
        }
        intent?.action = null // don't re-import on rotation
    }

    // ---- List ----

    private fun bindThumb(view: ImageView, id: String) {
        view.tag = id
        val cached = thumbs.get(id)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        view.setImageDrawable(null)
        scope.launch {
            // Sharp enough for the big covers (thumbnails are stored at 360 px wide).
            val bmp = Thumbs.load(Library.thumb(this@LibraryActivity, id), (180 * resources.displayMetrics.density).toInt())
                ?: return@launch
            thumbs.put(id, bmp)
            if (view.tag == id) view.setImageBitmap(bmp)
        }
    }

    private class Holder(root: View) {
        val thumb: ImageView = root.findViewById(R.id.thumb)
        val title: TextView = root.findViewById(R.id.title)
        val author: TextView = root.findViewById(R.id.author)
        val meta: TextView = root.findViewById(R.id.meta)
        val progress: ProgressBar = root.findViewById(R.id.progress)
        val percent: TextView = root.findViewById(R.id.percent)
    }

    private fun describe(item: Library.Item): String {
        val parts = ArrayList<String>()
        parts += when (item.kind) {
            Loader.Kind.DOCX -> "Word"
            Loader.Kind.HTML -> "Web"
            Loader.Kind.MD -> "Markdown"
            else -> item.kind.name
        }
        item.collection?.let { parts += it }
        if (item.kind == Loader.Kind.PDF && item.pages > 0) parts += "${item.pages} pages"
        if (item.chapters > 1) parts += "${item.chapters} chapters"
        val minutes = (item.words / 160f).toInt()
        parts += if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
        return parts.joinToString(" · ")
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: layoutInflater.inflate(R.layout.item_library, parent, false).also {
                it.tag = Holder(it)
                rounded(it.findViewById(R.id.thumb), 8)
            }
            val h = view.tag as Holder
            val item = items[position]
            h.title.text = item.title
            h.author.text = item.author ?: item.sourceName
            h.meta.text = listOfNotNull(Ratings.badge(this@LibraryActivity, item), describe(item)).joinToString(" · ")
            val pct = Library.progress(this@LibraryActivity, item)
            h.progress.progress = pct
            h.percent.text = when {
                pct >= 99 -> "Finished"
                pct == 0 -> "New"
                else -> "$pct%"
            }
            bindThumb(h.thumb, item.id)
            return view
        }
    }

    private class GridHolder(root: View) {
        val cover: View = root.findViewById(R.id.coverBox)
        val thumb: ImageView = root.findViewById(R.id.thumb)
        val badge: TextView = root.findViewById(R.id.badge)
        val progress: ProgressBar = root.findViewById(R.id.progress)
        val title: TextView = root.findViewById(R.id.title)
        val author: TextView = root.findViewById(R.id.author)
        val rating: TextView = root.findViewById(R.id.rating)
    }

    private val gridAdapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: layoutInflater.inflate(R.layout.item_library_grid, parent, false).also {
                it.tag = GridHolder(it)
                rounded(it.findViewById(R.id.coverBox), 12)
            }
            val h = view.tag as GridHolder
            val item = items[position]
            // Big book-shaped covers (2:3), whatever the column width.
            val colWidth = (parent as? GridView)?.columnWidth?.takeIf { it > 0 }
                ?: ((parent.width - parent.paddingStart - parent.paddingEnd - (16 * resources.displayMetrics.density).toInt()) / 2)
            if (colWidth > 0) h.cover.layoutParams = h.cover.layoutParams.apply { height = colWidth * 3 / 2 }
            h.title.text = item.title
            h.author.text = item.author ?: describe(item)
            val stars = Ratings.badge(this@LibraryActivity, item)
            h.rating.visibility = if (stars != null) View.VISIBLE else View.GONE
            h.rating.text = stars
            val pct = Library.progress(this@LibraryActivity, item)
            h.progress.progress = pct
            val status = Library.status(this@LibraryActivity, item)
            h.badge.visibility = if (status == Library.Status.FINISHED || status == Library.Status.WANT || status == Library.Status.DNF) View.VISIBLE else View.GONE
            h.badge.text = status.label
            bindThumb(h.thumb, item.id)
            return view
        }
    }

    override fun onStart() {
        super.onStart()
        Speaker.addListener(refresh)
        DriveSync.addListener(syncRefresh)
        Account.addListener(accountRefresh)
        Library.loadCurrentId(this)
        (pageViews[Tabs.ASK] as? AskPage)?.attach()
        pageViews[tab]?.refresh()
        reload()
        DriveSync.request(this)
    }

    override fun onStop() {
        Speaker.removeListener(refresh)
        DriveSync.removeListener(syncRefresh)
        Account.removeListener(accountRefresh)
        (pageViews[Tabs.ASK] as? AskPage)?.detach()
        super.onStop()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
