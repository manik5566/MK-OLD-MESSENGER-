package com.mkvip.bigdpbrowser

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.mkvip.bigdpbrowser.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val mainHandler = Handler(Looper.getMainLooper())
    private val startUrl = "https://www.messenger.com/login/"
    private val fbLoginFallbackUrl = "https://www.facebook.com/login.php?next=https%3A%2F%2Fwww.messenger.com%2F"
    private var triedFbFallback = false
    private val prefs by lazy { getSharedPreferences("mk_big_dp_prefs", Context.MODE_PRIVATE) }

    // User-tunable Big Profile Photo settings
    private var bigDpEnabled = true
    private var gridCols = 2          // 2 (like screenshot) or 1 (huge full width)
    private var showInnerCircle = true
    private var blurPx = 0            // 0 = crystal clear full photo like screenshot
    private var zoomPercent = 100     // 100..150
    private var brightnessPct = 100   // 65..125
    private var tileHeightPx = 220    // 160..340
    private var forceMode = false     // true = apply even if call URL isn't auto-detected

    private var micMuted = false
    private var speakerOn = true

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootLayout) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        loadSettings()
        permLauncher.launch(
            arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CAMERA
            )
        )
        configureAudio()
        setupWebView()
        setupControls()
        updateButtonLabels()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webView.canGoBack()) {
                    binding.webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    private fun loadSettings() {
        bigDpEnabled = prefs.getBoolean("bigDpEnabled", true)
        gridCols = prefs.getInt("gridCols", 2)
        showInnerCircle = prefs.getBoolean("showInnerCircle", true)
        blurPx = prefs.getInt("blurPx", 0)
        zoomPercent = prefs.getInt("zoomPercent", 100)
        brightnessPct = prefs.getInt("brightnessPct", 100)
        tileHeightPx = prefs.getInt("tileHeightPx", 220)
        forceMode = prefs.getBoolean("forceMode", false)
    }

    private fun saveSettings() {
        prefs.edit()
            .putBoolean("bigDpEnabled", bigDpEnabled)
            .putInt("gridCols", gridCols)
            .putBoolean("showInnerCircle", showInnerCircle)
            .putInt("blurPx", blurPx)
            .putInt("zoomPercent", zoomPercent)
            .putInt("brightnessPct", brightnessPct)
            .putInt("tileHeightPx", tileHeightPx)
            .putBoolean("forceMode", forceMode)
            .apply()
    }

    private fun configureAudio() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            am.isSpeakerphoneOn = speakerOn
            am.isMicrophoneMute = micMuted
        } catch (_: Throwable) {
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(binding.webView, true)

        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            textZoom = 95
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false
            userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        }

        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val scheme = request.url.scheme?.lowercase()
                return scheme != "http" && scheme != "https"
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                val host = Uri.parse(url).host ?: "messenger.com"
                binding.tvTitle.text = "MK MANIK OLD MESSAGER · " + host.removePrefix("www.")
                CookieManager.getInstance().flush()
                if (!triedFbFallback && host.contains("messenger.com", true) && !url.contains("/t/") && !url.contains("/call")) {
                    view.evaluateJavascript(
                        "(function(){var t=(document.body&&document.body.innerText||'').toLowerCase();var hasPw=!!document.querySelector('input[type=\"password\"]');return (!hasPw && t.indexOf('meaningful conversations')!==-1)?'PROMO':'OK';})()"
                    ) { result ->
                        if (result != null && result.contains("PROMO")) {
                            triedFbFallback = true
                            view.loadUrl(fbLoginFallbackUrl)
                        }
                    }
                }
                injectBigDpEngine()
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                mainHandler.postDelayed({ injectBigDpEngine() }, 450L)
            }
        }

        binding.webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                val origin = request.origin
                val isHttps = origin != null && origin.scheme.equals("https", true)
                val allowed = request.resources.filter {
                    it == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                        it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
                }.toTypedArray()
                runOnUiThread {
                    if (isHttps && allowed.isNotEmpty()) {
                        request.grant(allowed)
                    } else {
                        request.deny()
                    }
                }
            }
        }

        binding.webView.loadUrl(startUrl)
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener {
            if (binding.webView.canGoBack()) binding.webView.goBack()
        }

        binding.btnReload.setOnClickListener {
            binding.webView.reload()
        }

        binding.urlBar.setOnClickListener {
            val input = EditText(this).apply {
                setText(binding.webView.url ?: startUrl)
                setSingleLine(true)
            }
            AlertDialog.Builder(this)
                .setTitle("Open URL")
                .setView(input)
                .setPositiveButton("Go") { _, _ ->
                    val raw = input.text.toString().trim()
                    val url = if (raw.startsWith("http://") || raw.startsWith("https://")) {
                        raw
                    } else {
                        "https://" + raw
                    }
                    val scheme = Uri.parse(url).scheme?.lowercase()
                    if (scheme == "http" || scheme == "https") {
                        binding.webView.loadUrl(url)
                    }
                }
                .setNeutralButton("FB Login") { _, _ ->
                    triedFbFallback = true
                    binding.webView.loadUrl(fbLoginFallbackUrl)
                }
                .setNegativeButton("Messenger") { _, _ ->
                    triedFbFallback = false
                    binding.webView.loadUrl(startUrl)
                }
                .show()
        }

        binding.btnBigDpToggle.setOnClickListener {
            bigDpEnabled = !bigDpEnabled
            saveSettings()
            updateButtonLabels()
            injectBigDpEngine()
            Toast.makeText(
                this,
                if (bigDpEnabled) "Big Profile Photo ON" else "Big Profile Photo OFF",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnCols.setOnClickListener {
            gridCols = if (gridCols == 2) 1 else 2
            saveSettings()
            updateButtonLabels()
            injectBigDpEngine()
        }

        binding.btnCircle.setOnClickListener {
            showInnerCircle = !showInnerCircle
            saveSettings()
            updateButtonLabels()
            injectBigDpEngine()
        }

        binding.btnMic.setOnClickListener {
            micMuted = !micMuted
            configureAudio()
            updateButtonLabels()
        }

        binding.btnSpeaker.setOnClickListener {
            speakerOn = !speakerOn
            configureAudio()
            updateButtonLabels()
        }

        binding.btnStyle.setOnClickListener {
            showStyleDialog()
        }
    }

    private fun updateButtonLabels() {
        val accent = ContextCompat.getColor(this, R.color.accent)
        val elevated = ContextCompat.getColor(this, R.color.surface_elevated)
        val darkInk = 0xFF06121E.toInt()
        val white = ContextCompat.getColor(this, R.color.white)
        val emeraldSoft = ContextCompat.getColor(this, R.color.emerald_soft)
        val emerald = ContextCompat.getColor(this, R.color.emerald)
        val rose = ContextCompat.getColor(this, R.color.rose)
        val accentSoft = ContextCompat.getColor(this, R.color.accent_soft)

        binding.btnBigDpToggle.text = if (bigDpEnabled) "Big DP ON" else "Big DP OFF"
        binding.btnBigDpToggle.backgroundTintList =
            android.content.res.ColorStateList.valueOf(if (bigDpEnabled) accent else elevated)
        binding.btnBigDpToggle.setTextColor(if (bigDpEnabled) darkInk else white)

        binding.btnCols.text = if (gridCols == 2) "2-Col" else "1-Col"
        binding.btnCircle.text = if (showInnerCircle) "Circle ON" else "No Circle"

        binding.btnMic.text = if (micMuted) "Muted" else "Mic ON"
        binding.btnMic.backgroundTintList =
            android.content.res.ColorStateList.valueOf(if (micMuted) rose else emeraldSoft)
        binding.btnMic.setTextColor(if (micMuted) white else emerald)

        binding.btnSpeaker.text = if (speakerOn) "Speaker" else "Ear"
        binding.btnSpeaker.backgroundTintList =
            android.content.res.ColorStateList.valueOf(if (speakerOn) accentSoft else elevated)
        binding.btnSpeaker.setTextColor(if (speakerOn) accent else white)
    }

    private fun showStyleDialog() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }

        val tvBlur = TextView(this).apply { text = "Background Blur: " + blurPx + "px" }
        val sbBlur = SeekBar(this).apply { max = 16; progress = blurPx }
        sbBlur.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                blurPx = p
                tvBlur.text = "Background Blur: " + blurPx + "px"
                injectBigDpEngine()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        val tvZoom = TextView(this).apply {
            text = "Photo Zoom: " + zoomPercent + "%"
            setPadding(0, pad / 2, 0, 0)
        }
        val sbZoom = SeekBar(this).apply { max = 50; progress = (zoomPercent - 100).coerceIn(0, 50) }
        sbZoom.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                zoomPercent = 100 + p
                tvZoom.text = "Photo Zoom: " + zoomPercent + "%"
                injectBigDpEngine()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        val tvBright = TextView(this).apply {
            text = "Brightness: " + brightnessPct + "%"
            setPadding(0, pad / 2, 0, 0)
        }
        val sbBright = SeekBar(this).apply {
            max = 60
            progress = (brightnessPct - 65).coerceIn(0, 60)
        }
        sbBright.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                brightnessPct = 65 + p
                tvBright.text = "Brightness: " + brightnessPct + "%"
                injectBigDpEngine()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        val tvHeight = TextView(this).apply {
            text = "Call Tile Height: " + tileHeightPx + "px"
            setPadding(0, pad / 2, 0, 0)
        }
        val sbHeight = SeekBar(this).apply {
            max = 200
            progress = (tileHeightPx - 150).coerceIn(0, 200)
        }
        sbHeight.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                tileHeightPx = 150 + p
                tvHeight.text = "Call Tile Height: " + tileHeightPx + "px"
                injectBigDpEngine()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        val cbForce = CheckBox(this).apply {
            text = "Force Big DP even if call screen isn't detected"
            isChecked = forceMode
            setPadding(0, pad / 2, 0, 0)
            setOnCheckedChangeListener { _, checked ->
                forceMode = checked
                injectBigDpEngine()
            }
        }

        container.addView(tvBlur)
        container.addView(sbBlur)
        container.addView(tvZoom)
        container.addView(sbZoom)
        container.addView(tvBright)
        container.addView(sbBright)
        container.addView(tvHeight)
        container.addView(sbHeight)
        container.addView(cbForce)

        AlertDialog.Builder(this)
            .setTitle("Big Photo Call Style")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                saveSettings()
                injectBigDpEngine()
            }
            .setNegativeButton("Reset") { _, _ ->
                blurPx = 0
                zoomPercent = 100
                brightnessPct = 100
                tileHeightPx = 220
                forceMode = false
                gridCols = 2
                showInnerCircle = true
                saveSettings()
                updateButtonLabels()
                injectBigDpEngine()
            }
            .show()
    }

    private fun injectBigDpEngine() {
        val cfgJson = "{" +
            "\"enabled\":" + bigDpEnabled + "," +
            "\"cols\":" + gridCols + "," +
            "\"showCircle\":" + showInnerCircle + "," +
            "\"blur\":" + blurPx + "," +
            "\"zoom\":" + (zoomPercent / 100.0) + "," +
            "\"bright\":" + (brightnessPct / 100.0) + "," +
            "\"tileHeight\":" + tileHeightPx + "," +
            "\"force\":" + forceMode +
            "}"

        val script = """
(function() {
  var cfg = $cfgJson;
  window.__mkBigDpCfg = cfg;

  var root = document.documentElement;
  root.style.setProperty('--mk-dp-blur', cfg.blur + 'px');
  root.style.setProperty('--mk-dp-zoom', String(cfg.zoom));
  root.style.setProperty('--mk-dp-bright', String(cfg.bright));
  root.style.setProperty('--mk-dp-tile-h', cfg.tileHeight + 'px');

  var styleId = 'mk-big-dp-style';
  var styleEl = document.getElementById(styleId);
  if (!styleEl) {
    styleEl = document.createElement('style');
    styleEl.id = styleId;
    (document.head || document.documentElement).appendChild(styleEl);
  }

  var hideCircleCss = cfg.showCircle ? '' :
    'body.mk-big-dp-call .mk-big-dp-tile img.mk-avatar-src, ' +
    'body.mk-big-dp-call .mk-big-dp-tile svg.mk-avatar-src { opacity: 0 !important; }';

  styleEl.textContent =
    'a[href*="play.google.com"], a[href*="apps.apple.com"] { display: none !important; }' +
    'body.mk-big-dp-call .mk-big-dp-tile { position: relative !important; isolation: isolate !important; overflow: hidden !important; background: #0a0b0f !important; min-height: var(--mk-dp-tile-h) !important; border-radius: 10px !important; }' +
    'body.mk-big-dp-call .mk-big-dp-layer {' +
    '  position: absolute !important; inset: 0 !important; z-index: -1 !important;' +
    '  background-size: cover !important; background-position: center center !important; background-repeat: no-repeat !important;' +
    '  filter: blur(var(--mk-dp-blur)) brightness(var(--mk-dp-bright)) !important;' +
    '  transform: scale(var(--mk-dp-zoom)) !important;' +
    '  opacity: 1 !important; pointer-events: none !important;' +
    '}' +
    'body.mk-big-dp-call .mk-big-dp-unblur { filter: none !important; -webkit-filter: none !important; opacity: 1 !important; background-size: cover !important; background-position: center !important; }' +
    'body.mk-big-dp-call .mk-big-dp-grid { display: grid !important; grid-template-columns: repeat(' + cfg.cols + ', minmax(0, 1fr)) !important; gap: 6px !important; padding: 6px !important; }' +
    '#mk-big-dp-fullscreen {' +
    '  position: fixed !important; inset: 0 !important; z-index: 0 !important;' +
    '  background-size: cover !important; background-position: center center !important; background-repeat: no-repeat !important;' +
    '  filter: blur(var(--mk-dp-blur)) brightness(var(--mk-dp-bright)) !important;' +
    '  transform: scale(var(--mk-dp-zoom)) !important;' +
    '  pointer-events: none !important; transition: background-image 0.25s ease !important;' +
    '}' +
    'body.mk-big-dp-solo #mount_0_0_00, body.mk-big-dp-solo [role="main"] { background: transparent !important; }' +
    hideCircleCss;

  function cleanUp() {
    document.body.classList.remove('mk-big-dp-call', 'mk-big-dp-solo');
    var fs = document.getElementById('mk-big-dp-fullscreen');
    if (fs) fs.remove();
    document.querySelectorAll('.mk-big-dp-layer').forEach(function(n) { n.remove(); });
    document.querySelectorAll('.mk-big-dp-tile').forEach(function(n) { n.classList.remove('mk-big-dp-tile'); });
    document.querySelectorAll('.mk-big-dp-grid').forEach(function(n) { n.classList.remove('mk-big-dp-grid'); });
    document.querySelectorAll('.mk-avatar-src').forEach(function(n) { n.classList.remove('mk-avatar-src'); });
  }

  function isCallScreen() {
    if (cfg.force) return true;
    var href = (location.href || '').toLowerCase();
    if (/\/(call|groupcall|rtc|room|rooms|videocall|audiocall)/.test(href)) return true;
    var txt = (document.body.innerText || '').toLowerCase();
    var hasCallWords =
      txt.indexOf('participants') !== -1 ||
      txt.indexOf('joined the call') !== -1 ||
      txt.indexOf('leave call') !== -1 ||
      txt.indexOf('end call') !== -1 ||
      txt.indexOf('hang up') !== -1 ||
      txt.indexOf('mute microphone') !== -1 ||
      txt.indexOf('calling') !== -1;
    var hasCallBtn = !!document.querySelector(
      'button[aria-label*="Leave call" i], button[aria-label*="End call" i], button[aria-label*="Hang up" i], button[aria-label*="Mute" i], [role="button"][aria-label*="Leave" i]'
    );
    return hasCallWords || hasCallBtn;
  }

  function extractUrlFromEl(el) {
    if (!el) return null;
    if (el.tagName === 'IMG' && el.src && /^https?:\/\//i.test(el.src)) {
      if ((el.naturalWidth || el.width || 0) >= 24) return el.src;
    }
    if (el.tagName === 'IMAGE' || el.tagName === 'image') {
      var h = el.getAttribute('href') || el.getAttribute('xlink:href');
      if (h && /^https?:\/\//i.test(h)) return h;
    }
    var bg = el.style && el.style.backgroundImage ? el.style.backgroundImage : '';
    if (!bg) {
      try { bg = window.getComputedStyle(el).backgroundImage || ''; } catch (e) {}
    }
    if (bg && bg !== 'none') {
      var m = bg.match(/url\(["']?(https?:\/\/[^"')]+)["']?\)/i);
      if (m && m[1]) return m[1];
    }
    return null;
  }

  function looksLikeProfilePhoto(url) {
    if (!url) return false;
    var l = url.toLowerCase();
    if (l.indexOf('emoji') !== -1 || l.indexOf('rsrc.php') !== -1 || l.indexOf('static.xx.fbcdn.net') !== -1) return false;
    return l.indexOf('scontent') !== -1 || l.indexOf('fbcdn') !== -1 || l.indexOf('graph.facebook') !== -1 || l.indexOf('lookaside') !== -1;
  }

  function findTileRoot(el) {
    var cur = el;
    var best = null;
    for (var i = 0; i < 8 && cur && cur !== document.body; i++) {
      var r = cur.getBoundingClientRect();
      if (r.width >= 100 && r.height >= 100 && r.width <= window.innerWidth * 0.98) {
        best = cur;
        if (cur.getAttribute('role') === 'gridcell' || cur.hasAttribute('data-testid')) return cur;
      }
      cur = cur.parentElement;
    }
    return best;
  }

  function applyBigDp() {
    if (!cfg.enabled || !document.body) { cleanUp(); return; }
    if (!isCallScreen()) { cleanUp(); return; }

    document.body.classList.add('mk-big-dp-call');

    // Remove blur/dim filters on any existing call background layers
    document.querySelectorAll('div[style*="blur"], img[style*="blur"]').forEach(function(el) {
      el.classList.add('mk-big-dp-unblur');
    });

    var candidates = Array.from(document.querySelectorAll('img, image, div[style*="background-image"]'));
    var foundUrls = [];
    var tiles = new Set();

    candidates.forEach(function(el) {
      var url = extractUrlFromEl(el);
      if (!looksLikeProfilePhoto(url)) return;
      var rect = el.getBoundingClientRect();
      if (rect.width < 22 || rect.height < 22) return;

      var tile = findTileRoot(el);
      if (!tile) return;

      el.classList.add('mk-avatar-src');
      tile.classList.add('mk-big-dp-tile');
      tiles.add(tile);
      if (foundUrls.indexOf(url) === -1) foundUrls.push(url);

      var layer = tile.querySelector(':scope > .mk-big-dp-layer');
      if (!layer) {
        layer = document.createElement('div');
        layer.className = 'mk-big-dp-layer';
        tile.insertBefore(layer, tile.firstChild);
      }
      var desired = 'url("' + url.replace(/"/g, '\\"') + '")';
      if (layer.style.backgroundImage !== desired) {
        layer.style.backgroundImage = desired;
      }
    });

    // If 2+ tiles share a parent grid/list, apply clean user-selected column count
    if (tiles.size >= 2) {
      var parentCounts = new Map();
      tiles.forEach(function(t) {
        if (t.parentElement) {
          parentCounts.set(t.parentElement, (parentCounts.get(t.parentElement) || 0) + 1);
        }
      });
      parentCounts.forEach(function(cnt, parent) {
        if (cnt >= 2) parent.classList.add('mk-big-dp-grid');
      });
    }

    // 1-on-1 Inbox Call full-screen big DP mode
    if (foundUrls.length === 1 || tiles.size === 1) {
      document.body.classList.add('mk-big-dp-solo');
      var fs = document.getElementById('mk-big-dp-fullscreen');
      if (!fs) {
        fs = document.createElement('div');
        fs.id = 'mk-big-dp-fullscreen';
        document.body.insertBefore(fs, document.body.firstChild);
      }
      fs.style.backgroundImage = 'url("' + foundUrls[0].replace(/"/g, '\\"') + '")';
    } else {
      document.body.classList.remove('mk-big-dp-solo');
      var oldFs = document.getElementById('mk-big-dp-fullscreen');
      if (oldFs) oldFs.remove();
    }
  }

  applyBigDp();

  if (!window.__mkBigDpObserver) {
    window.__mkBigDpObserver = new MutationObserver(function() {
      if (window.__mkBigDpTimer) return;
      window.__mkBigDpTimer = setTimeout(function() {
        window.__mkBigDpTimer = null;
        if (window.__mkBigDpCfg) applyBigDp();
      }, 250);
    });
    window.__mkBigDpObserver.observe(document.documentElement, { childList: true, subtree: true });
    setInterval(applyBigDp, 1200);
  }
})();
        """.trimIndent()

        binding.webView.evaluateJavascript(script, null)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        binding.webView.destroy()
        super.onDestroy()
    }
}
