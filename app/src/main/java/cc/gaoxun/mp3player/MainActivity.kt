package cc.gaoxun.mp3player

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executors
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private val permission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val adapter = SongAdapter()
    private var allSongs = emptyList<Song>()
    private var songs = emptyList<Song>() // the ones shown: all, or those matching the search
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var asked = false
    private var seeking = false
    private var earphoneDialog: AlertDialog? = null
    private var navInset = 0
    private var barPaddingBottom = 0
    private var listPaddingBottom = 0

    private lateinit var count: TextView
    private lateinit var shuffleAll: Button
    private lateinit var list: RecyclerView
    private lateinit var empty: View
    private lateinit var emptyText: TextView
    private lateinit var searchBox: View
    private lateinit var search: EditText
    private lateinit var clearSearch: View
    private lateinit var emptyButton: Button
    private lateinit var playerBar: View
    private lateinit var nowTitle: TextView
    private lateinit var nowArtist: TextView
    private lateinit var position: TextView
    private lateinit var duration: TextView
    private lateinit var seek: SeekBar
    private lateinit var shuffle: ImageButton
    private lateinit var playPause: ImageButton
    private lateinit var repeat: ImageButton

    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) loadSongs() else showPermissionNeeded()
        }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = updatePlayer()

        override fun onPlayerError(error: PlaybackException) {
            val title = controller?.currentMediaItem?.mediaMetadata?.title ?: return
            Toast.makeText(this@MainActivity, getString(R.string.cant_play, title), Toast.LENGTH_SHORT).show()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        asked = savedInstanceState?.getBoolean(KEY_ASKED) ?: false

        val header = findViewById<View>(R.id.header)
        count = findViewById(R.id.count)
        shuffleAll = findViewById(R.id.shuffleAll)
        list = findViewById(R.id.list)
        empty = findViewById(R.id.empty)
        emptyText = findViewById(R.id.emptyText)
        searchBox = findViewById(R.id.searchBox)
        search = findViewById(R.id.search)
        clearSearch = findViewById(R.id.clearSearch)
        emptyButton = findViewById(R.id.emptyButton)
        playerBar = findViewById(R.id.playerBar)
        nowTitle = findViewById(R.id.nowTitle)
        nowArtist = findViewById(R.id.nowArtist)
        position = findViewById(R.id.position)
        duration = findViewById(R.id.duration)
        seek = findViewById(R.id.seek)
        shuffle = findViewById(R.id.shuffle)
        playPause = findViewById(R.id.playPause)
        repeat = findViewById(R.id.repeat)

        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        val headerPaddingTop = header.paddingTop
        barPaddingBottom = playerBar.paddingBottom
        listPaddingBottom = list.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom // covers the nav bar when open
            root.updatePadding(left = bars.left, right = bars.right, bottom = ime)
            header.updatePadding(top = headerPaddingTop + bars.top)
            navInset = if (ime > 0) 0 else bars.bottom
            applyBottomInset()
            WindowInsetsCompat.CONSUMED
        }

        val clearOnBack = onBackPressedDispatcher.addCallback(this, enabled = false) { search.text.clear() }
        search.doAfterTextChanged {
            clearSearch.isVisible = !it.isNullOrEmpty()
            clearOnBack.isEnabled = !it.isNullOrEmpty()
            applySearch()
        }
        search.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) hideKeyboard()
            action == EditorInfo.IME_ACTION_SEARCH
        }
        clearSearch.setOnClickListener { search.text.clear() }
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(view: RecyclerView, state: Int) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard()
            }
        })

        findViewById<View>(R.id.earphoneButtons).setOnClickListener { showEarphoneButtons() }
        shuffleAll.setOnClickListener { shuffleAll() }
        playPause.setOnClickListener { togglePlay() }
        findViewById<View>(R.id.next).setOnClickListener { controller?.seekToNext() }
        findViewById<View>(R.id.previous).setOnClickListener { controller?.seekToPrevious() }
        shuffle.setOnClickListener { controller?.run { shuffleModeEnabled = !shuffleModeEnabled } }
        repeat.setOnClickListener {
            controller?.run {
                repeatMode = when (repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) position.text = formatTime(progress.toLong())
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                seeking = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                seeking = false
                controller?.seekTo(bar.progress.toLong())
            }
        })
    }

    override fun onStart() {
        super.onStart()
        connect()
        when {
            hasPermission() -> loadSongs()
            !asked -> {
                asked = true
                requestPermission.launch(permission)
            }
            else -> showPermissionNeeded()
        }
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_ASKED, asked)
    }

    override fun onDestroy() {
        earphoneDialog?.dismiss()
        io.shutdown()
        super.onDestroy()
    }

    private fun connect() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture !== future) return@addListener
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(playerListener)
            updatePlayer()
            handler.post(tick)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun loadSongs() {
        val context = applicationContext
        io.execute {
            val loaded = runCatching { querySongs(context) }.getOrDefault(emptyList())
            runOnUiThread { if (!isDestroyed) showSongs(loaded) }
        }
    }

    private fun showSongs(loaded: List<Song>) {
        allSongs = loaded
        applySearch()
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun applySearch() {
        val query = search.text.toString()
        songs = if (query.isBlank()) allSongs else allSongs.filter { it.matches(query) }
        adapter.notifyDataSetChanged()
        searchBox.isVisible = allSongs.isNotEmpty()
        count.text = resources.getQuantityString(R.plurals.song_count, songs.size, songs.size)
        count.isVisible = songs.isNotEmpty()
        shuffleAll.isVisible = songs.isNotEmpty()
        if (allSongs.isEmpty()) emptyText.setText(R.string.no_songs)
        else emptyText.text = getString(R.string.no_matches, query.trim())
        emptyButton.isVisible = false
        empty.isVisible = songs.isEmpty()
    }

    @SuppressLint("InflateParams") // a dialog's view has no parent yet
    private fun showEarphoneButtons() {
        if (earphoneDialog?.isShowing == true) return
        hideKeyboard()
        val view = layoutInflater.inflate(R.layout.dialog_earphone_buttons, null)
        val settings = PressSettings(this)
        bindPress(view.findViewById(R.id.pressOnce), settings, Press.ONCE)
        bindPress(view.findViewById(R.id.pressTwice), settings, Press.TWICE)
        bindPress(view.findViewById(R.id.pressThreeTimes), settings, Press.THREE_TIMES)
        earphoneDialog = AlertDialog.Builder(this)
            .setTitle(R.string.earphone_buttons)
            .setView(view)
            .setPositiveButton(R.string.done, null)
            .show()
    }

    private fun bindPress(spinner: Spinner, settings: PressSettings, press: Press) {
        val actions = press.choices
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, actions.map { getString(it.label) })
            .apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spinner.setSelection(actions.indexOf(settings[press]))
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                settings[press] = actions[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>) = Unit
        }
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
    }

    private fun showPermissionNeeded() {
        showSongs(emptyList())
        // After a second "Don't allow", Android stops asking, so send the user to the app's settings.
        val canAsk = shouldShowRequestPermissionRationale(permission)
        emptyText.setText(R.string.permission_needed)
        emptyButton.setText(if (canAsk) R.string.allow else R.string.open_settings)
        emptyButton.setOnClickListener {
            if (canAsk) requestPermission.launch(permission)
            else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        emptyButton.isVisible = true
    }

    /** Plays the list from [index]; keeps the queue (and its shuffle order) when it already is this list. */
    private fun play(index: Int) {
        val c = controller ?: return
        val sameQueue = c.mediaItemCount == songs.size &&
            (0 until c.mediaItemCount).all { c.getMediaItemAt(it).mediaId == songs[it].id.toString() }
        if (!sameQueue) c.setMediaItems(songs.map(Song::toMediaItem), index, 0)
        else if (c.currentMediaItemIndex != index || c.playbackState == Player.STATE_ENDED) c.seekTo(index, 0)
        c.prepare()
        c.play()
    }

    private fun shuffleAll() {
        val c = controller ?: return
        if (songs.isEmpty()) return
        c.shuffleModeEnabled = true
        c.setMediaItems(songs.map(Song::toMediaItem), Random.nextInt(songs.size), 0)
        c.prepare()
        c.play()
    }

    private fun togglePlay() {
        val c = controller ?: return
        if (!showsPlay(c)) return c.pause()
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
        c.play()
    }

    private fun showsPlay(c: Player) =
        !c.playWhenReady || c.playbackState == Player.STATE_IDLE || c.playbackState == Player.STATE_ENDED

    private fun updatePlayer() {
        val c = controller
        val item = c?.currentMediaItem
        if (playerBar.isVisible != (item != null)) {
            playerBar.isVisible = item != null
            applyBottomInset()
        }
        adapter.setCurrent(item?.mediaId)
        if (c == null || item == null) return
        nowTitle.text = item.mediaMetadata.title
        nowArtist.text = item.mediaMetadata.artist ?: getString(R.string.unknown_artist)
        val showPlay = showsPlay(c)
        playPause.setImageResource(if (showPlay) R.drawable.ic_play else R.drawable.ic_pause)
        playPause.contentDescription = getString(if (showPlay) R.string.play else R.string.pause)
        shuffle.imageTintList = tint(c.shuffleModeEnabled)
        shuffle.contentDescription = getString(if (c.shuffleModeEnabled) R.string.shuffle_on else R.string.shuffle_off)
        repeat.setImageResource(if (c.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
        repeat.imageTintList = tint(c.repeatMode != Player.REPEAT_MODE_OFF)
        repeat.contentDescription = getString(
            when (c.repeatMode) {
                Player.REPEAT_MODE_ONE -> R.string.repeat_one
                Player.REPEAT_MODE_ALL -> R.string.repeat_all
                else -> R.string.repeat_off
            }
        )
        updateProgress()
    }

    private fun updateProgress() {
        val c = controller ?: return
        if (c.currentMediaItem == null) return
        val total = c.duration
        val known = total != C.TIME_UNSET && total > 0
        seek.isEnabled = known
        seek.max = if (known) total.toInt() else 1
        if (!seeking) {
            seek.progress = if (known) c.currentPosition.toInt() else 0
            position.text = formatTime(c.currentPosition)
        }
        duration.text = if (known) formatTime(total) else ""
    }

    // The player bar sits above the navigation bar when shown; otherwise the list scrolls clear of it.
    private fun applyBottomInset() {
        playerBar.updatePadding(bottom = barPaddingBottom + if (playerBar.isVisible) navInset else 0)
        list.updatePadding(bottom = listPaddingBottom + if (playerBar.isVisible) 0 else navInset)
    }

    private fun tint(on: Boolean) = ColorStateList.valueOf(getColor(if (on) R.color.accent else R.color.text2))

    private inner class SongAdapter : RecyclerView.Adapter<SongAdapter.Holder>() {
        private var currentId: String? = null

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.icon)
            val title: TextView = view.findViewById(R.id.title)
            val subtitle: TextView = view.findViewById(R.id.subtitle)

            init {
                view.setOnClickListener {
                    val index = bindingAdapterPosition
                    if (index != RecyclerView.NO_POSITION) play(index)
                }
            }
        }

        fun setCurrent(id: String?) {
            if (id == currentId) return
            val old = currentId
            currentId = id
            for (changed in listOf(old, id)) {
                val index = songs.indexOfFirst { it.id.toString() == changed }
                if (index >= 0) notifyItemChanged(index)
            }
        }

        override fun getItemCount() = songs.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(layoutInflater.inflate(R.layout.item_song, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val song = songs[position]
            val current = song.id.toString() == currentId
            holder.title.text = song.title
            holder.title.setTextColor(getColor(if (current) R.color.accent else R.color.text))
            holder.subtitle.text = getString(
                R.string.song_subtitle, song.artist ?: getString(R.string.unknown_artist), formatTime(song.duration)
            )
            holder.icon.backgroundTintList = if (current) ColorStateList.valueOf(getColor(R.color.accent)) else null
            holder.icon.imageTintList = ColorStateList.valueOf(getColor(if (current) R.color.on_accent else R.color.text2))
        }
    }

    private companion object {
        const val KEY_ASKED = "asked"
    }
}
