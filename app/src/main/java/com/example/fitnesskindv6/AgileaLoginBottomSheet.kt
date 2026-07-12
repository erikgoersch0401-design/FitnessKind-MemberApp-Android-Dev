package com.example.fitnesskindv6

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class AgileaLoginBottomSheet : BottomSheetDialogFragment() {

    private lateinit var webView: WebView
    private lateinit var pbLoading: ProgressBar

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.bottom_sheet_agilea_login, container, false)
        webView = view.findViewById(R.id.webViewLogin)
        pbLoading = view.findViewById(R.id.pbLoadingLogin)
        
        view.findViewById<View>(R.id.btn_close_agilea).setOnClickListener {
            dismiss()
        }

        return view
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pbLoading.visibility = View.GONE
                // Nur schließen, wenn wir wirklich auf der Zielseite sind und NICHT im Login-Redirect-Parameter
                if (url != null && url.contains("mein-studio") && !url.contains("login")) {
                    CookieManager.getInstance().flush()
                    dismiss()
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }
        }

        webView.loadUrl("https://fitnessking.membr.de/verwaltung/mein-studio")
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme
}