package com.example.fitnesskindv6

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class QrCheckInBottomSheet : BottomSheetDialogFragment() {

    private lateinit var webView: WebView
    private lateinit var pbLoading: ProgressBar
    private lateinit var tvQrHint: android.widget.TextView

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.bottom_sheet_qr_checkin, container, false)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        webView = view.findViewById(R.id.webViewQr)
        pbLoading = view.findViewById(R.id.pbLoading)
        tvQrHint = view.findViewById(R.id.tvQrHint)
        val btnClose = view.findViewById<android.widget.Button>(R.id.btnCloseQrSheet)

        setupHintText()
        btnClose.setOnClickListener {
            dismiss()
        }

        setupWebView()
        loadAgilea()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pbLoading.visibility = View.GONE
                
                // Wir führen das CSS-Fix-Script immer aus, wenn die Seite geladen ist.
                // Es prüft intern, ob der QR-Code da ist. Wenn ja -> Zentrieren.
                // Wenn nein (Login-Seite) -> Nichts tun, normales Login-Formular zeigen.
                applyQrCodeStyling()
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }
        }
    }

    private fun loadAgilea() {
        pbLoading.visibility = View.VISIBLE
        webView.loadUrl("https://fitnessking.membr.de/verwaltung/mein-studio")
    }

    private fun setupHintText() {
        val sharedPref = requireActivity().getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
        val username = sharedPref.getString("username", "Nutzer") ?: "Nutzer"
        
        val hint = """
            Hallo $username,
            
            um dir den QR-Code für den Zutritt ins Studio anzeigen zu lassen, logge dich bitte mit den Zugangsdaten aus deiner Mitgliedschaft ein.
            
            Du kennst deine nicht? Klicke bitte auf:
            Profil Einstellungen -> Sicherheit - Zugangsdaten -> und bei Agilea aufs große i -> öffne den Reiter Registrierung/Anmeldung für die Anleitung.
            
            Du kannst zudem auf das Agilea Icon klicken, um die Seite zu öffnen.
        """.trimIndent()
        
        tvQrHint.text = hint
    }

    private fun applyQrCodeStyling() {
        val js = """
            (function() {
                var qr = document.getElementsByClassName('qrCodeImage')[0];
                if (qr) {
                    // QR-Code Modus: Alles andere weg, QR mittig und GROSS
                    document.body.style.backgroundColor = 'white';
                    document.documentElement.style.height = '100%';
                    document.body.style.height = '100%';
                    document.body.style.margin = '0';
                    document.body.style.display = 'flex';
                    document.body.style.justifyContent = 'center';
                    document.body.style.alignItems = 'center';
                    document.body.style.overflow = 'hidden';

                    var all = document.body.children;
                    for (var i = 0; i < all.length; i++) {
                        if (!all[i].contains(qr)) {
                            all[i].style.display = 'none';
                        }
                    }

                    var current = qr;
                    while (current && current !== document.body) {
                        current.style.display = 'block';
                        current.style.visibility = 'visible';
                        current.style.margin = '0';
                        current.style.padding = '0';
                        current = current.parentElement;
                    }
                    
                    qr.style.display = 'block';
                    qr.style.margin = '0 auto';
                    qr.style.width = '90vw';
                    qr.style.height = '90vw';
                    qr.style.maxWidth = '100%';
                    qr.style.maxHeight = '100%';
                    qr.style.objectFit = 'contain';
                } else {
                    // Login Modus: Bereich E-Mail bis Button zentrieren, Logo weg
                    var loginForm = document.querySelector('form');
                    if (loginForm) {
                        // 1. Ganzkörper-Styling für Zentrierung
                        document.documentElement.style.height = '100%';
                        document.body.style.height = '100%';
                        document.body.style.margin = '0';
                        document.body.style.display = 'flex';
                        document.body.style.justifyContent = 'center';
                        document.body.style.alignItems = 'center';
                        document.body.style.backgroundColor = 'white';
                        document.body.style.overflow = 'hidden';

                        // 2. Alles außer dem Formularpfad verstecken
                        var all = document.body.children;
                        for (var i = 0; i < all.length; i++) {
                            if (!all[i].contains(loginForm)) {
                                all[i].style.display = 'none';
                            }
                        }

                        // 3. Innerhalb des Formular-Containers: Logos und Texte radikal entfernen
                        var container = loginForm.parentElement;
                        container.style.display = 'flex';
                        container.style.flexDirection = 'column';
                        container.style.alignItems = 'center';
                        container.style.width = '100%';
                        container.style.maxWidth = '300px';
                        container.style.padding = '10px';
                        container.style.boxSizing = 'border-box';
                        
                        // Suche und verstecke alle Bilder (Logos), Header und Texte oberhalb der Inputs
                        var unwanted = container.querySelectorAll('img, svg, h1, h2, h3, h4, .logo, .header, p, hr, .alert, ul, ol');
                        unwanted.forEach(el => {
                            // Passwort-vergessen Link behalten (oft ein 'a' oder enthält 'a')
                            if (el.innerText.toLowerCase().indexOf('passwort') === -1 && el.innerText.toLowerCase().indexOf('forgot') === -1) {
                                el.style.display = 'none';
                            }
                        });

                        // 4. Formular-Elemente für den quadratischen Viewport optimieren
                        loginForm.style.width = '100%';
                        var inputs = loginForm.querySelectorAll('input');
                        inputs.forEach(inp => {
                            inp.style.marginBottom = '10px';
                            inp.style.padding = '12px';
                            inp.style.fontSize = '16px';
                            inp.style.width = '100%';
                            inp.style.border = '1px solid #ccc';
                            inp.style.borderRadius = '4px';
                            inp.style.boxSizing = 'border-box';
                        });

                        var btn = loginForm.querySelector('button') || loginForm.querySelector('input[type="submit"]');
                        if (btn) {
                            btn.style.width = '100%';
                            btn.style.padding = '14px';
                            btn.style.marginTop = '10px';
                            btn.style.fontSize = '16px';
                            btn.style.fontWeight = 'bold';
                            btn.style.backgroundColor = '#333';
                            btn.style.color = 'white';
                            btn.style.border = 'none';
                            btn.style.borderRadius = '4px';
                        }
                    }
                }
            })()
        """.trimIndent()

        webView.evaluateJavascript(js, null)
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme
}
