package net.oxog.phonebox.deskpanel

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.*
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream

class FailSaveMonitorActivity:Activity(){
    private lateinit var panel:WebView
    private val feed=FailSaveMonitorFeed()
    private val prefs by lazy{getSharedPreferences("failsave-monitor",MODE_PRIVATE)}
    private var active=false
    @Volatile private var settingsOpen=false
    private var dialog:AlertDialog?=null
    private val origin="https://appassets.androidplatform.net/assets/www/failsave-monitor.html"
    private fun config()=FailSaveMonitorFeed.Settings(prefs.getString("host","")?:"",prefs.getInt("port",1883),
        prefs.getString("user","")?:"",prefs.getString("password","")?:"",prefs.getBoolean("tls",false),prefs.getString("topic","")?:"")
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val assets=WebViewAssetLoader.Builder().addPathHandler("/assets/",WebViewAssetLoader.AssetsPathHandler(this)).build()
        panel=WebView(this)
        panel.settings.apply{
            javaScriptEnabled=true
            domStorageEnabled=true
            allowFileAccess=false
            allowContentAccess=false
            javaScriptCanOpenWindowsAutomatically=false
            setSupportMultipleWindows(false)
        }
        panel.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,url:String)=true
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest)=true
            override fun shouldInterceptRequest(view:WebView,url:String):WebResourceResponse?{
                val allowed=listOf(origin,origin.replace(".html",".js"),origin.replace(".html",".css"))
                if(url in allowed) return assets.shouldInterceptRequest(android.net.Uri.parse(url))
                return WebResourceResponse("text/plain","UTF-8",ByteArrayInputStream(ByteArray(0)))
            }
            override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest)=shouldInterceptRequest(view,request.url.toString())
        }
        panel.addJavascriptInterface(object{
            @JavascriptInterface fun snapshot()=feed.snapshot()
            @JavascriptInterface fun settings(){runOnUiThread{if(active) showSettings()}}
            @JavascriptInterface fun testNetwork(){runOnUiThread{if(active)feed.testNetwork(config())}}
            @JavascriptInterface fun reconnect(){runOnUiThread{if(active)feed.start(config())}}
            @JavascriptInterface fun showJson(){runOnUiThread{if(active)showRawJson()}}
            @JavascriptInterface fun rotationSeconds()=prefs.getInt("rotationSeconds",60)
            @JavascriptInterface fun rotationPaused()=settingsOpen
        },"FailSave")
        setContentView(panel)
        panel.loadUrl(origin)
        immersive()
    }
    private fun immersive(){window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE}
    override fun onWindowFocusChanged(hasFocus:Boolean){super.onWindowFocusChanged(hasFocus);if(hasFocus)immersive()}
    override fun onResume(){super.onResume();active=true;feed.start(config());if(::panel.isInitialized)panel.onResume()}
    override fun onPause(){active=false;feed.stop();if(::panel.isInitialized)panel.onPause();super.onPause()}
    override fun onDestroy(){dialog?.dismiss();feed.close();if(::panel.isInitialized){panel.removeJavascriptInterface("FailSave");panel.destroy()};super.onDestroy()}
    @Deprecated("Deprecated in Java") override fun onBackPressed(){showSettings()}
    private fun showRawJson(){
        if(dialog?.isShowing==true)return
        val raw=feed.rawJson()
        val pretty=runCatching{org.json.JSONObject(raw).toString(2)}.getOrDefault(raw)
        val view=TextView(this).apply{text=if(raw.isBlank())"Ainda não foi recebido JSON no tópico principal." else pretty;setTextIsSelectable(true);typeface=android.graphics.Typeface.MONOSPACE;setPadding(24,16,24,16)}
        val scroll=ScrollView(this).apply{addView(view)}
        val d=AlertDialog.Builder(this).setTitle("JSON recebido · tópico principal").setView(scroll).setPositiveButton("Fechar",null).setNeutralButton("Copiar JSON"){_,_->
            if(raw.isNotBlank())(getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("MQTT JSON",raw))
        }.create()
        dialog=d;settingsOpen=true;d.setOnDismissListener{settingsOpen=false};d.show()
    }
    private fun showSettings(){
        if(dialog?.isShowing==true)return
        val c=config()
        val layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,8,24,8)}
        fun input(label:String,value:String,type:Int):EditText{
            layout.addView(TextView(this).apply{text=label})
            return EditText(this).apply{inputType=type;setSingleLine(true);setText(value);layout.addView(this)}
        }
        val host=input("Broker MQTT (IP ou DNS)",c.host,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val port=input("Porta",c.port.toString(),InputType.TYPE_CLASS_NUMBER)
        val user=input("Utilizador (apenas leitura)",c.user,InputType.TYPE_CLASS_TEXT)
        val password=input("Palavra-passe",c.password,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val topicInput=input("Tópico base MQTT (exato)",c.topic,InputType.TYPE_CLASS_TEXT)
        val rotation=input("Rotação automática (segundos; 0 = desligada)",prefs.getInt("rotationSeconds",60).toString(),InputType.TYPE_CLASS_NUMBER)
        val tls=CheckBox(this).apply{text="TLS (certificado válido)";isChecked=c.tls;layout.addView(this)}
        layout.addView(TextView(this).apply{text="Sem TLS, as credenciais circulam sem cifragem. Usa apenas uma rede local de confiança. A configuração fica guardada neste dispositivo."})
        val scroll=ScrollView(this).apply{addView(layout)}
        val d=AlertDialog.Builder(this).setTitle("FAILSAVE MONITOR · MQTT").setView(scroll).setNegativeButton("Cancelar",null).setPositiveButton("Guardar e ligar",null).create()
        dialog=d
        settingsOpen=true
        d.setOnDismissListener{settingsOpen=false}
        d.setOnShowListener{
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val h=host.text.toString().trim();val p=port.text.toString().toIntOrNull();val vp=topicInput.text.toString().trim()
                val seconds=rotation.text.toString().toIntOrNull()
                if(seconds==null||(seconds!=0&&seconds !in 10..3600)){rotation.error="0 ou 10–3600 segundos";return@setOnClickListener}
                if(!vp.matches(Regex("[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*"))||vp.length>100){topicInput.error="Prefixo MQTT inválido";return@setOnClickListener}
                if(!h.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]{0,252}")) || p==null || p !in 1..65535){
                    host.error="IP IPv4 ou DNS e porta válida";return@setOnClickListener
                }
                prefs.edit().putString("host",h).putInt("port",p).putString("user",user.text.toString()).putString("password",password.text.toString()).putBoolean("tls",tls.isChecked).putString("topic",vp).putInt("rotationSeconds",seconds).apply()
                d.dismiss();if(active && config()!=c)feed.start(config())
            }
        }
        d.show()
    }
}
