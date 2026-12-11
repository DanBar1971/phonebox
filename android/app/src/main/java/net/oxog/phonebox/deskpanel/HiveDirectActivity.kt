package net.oxog.phonebox.deskpanel

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.*
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream

class HiveDirectActivity:Activity(){
    private lateinit var panel:WebView
    private val feed=HiveDirectFeed()
    private val prefs by lazy{getSharedPreferences("hive-direct",MODE_PRIVATE)}
    private var active=false
    @Volatile private var settingsOpen=false
    private var dialog:Dialog?=null
    private val origin="https://appassets.androidplatform.net/assets/www/hive-direct.html"
    private fun config()=HiveDirectFeed.Settings(prefs.getString("host","")?:"",prefs.getInt("port",1883),
        prefs.getString("user","")?:"",prefs.getString("password","")?:"",prefs.getBoolean("tls",false),prefs.getString("visionPrefix","frigate")?:"frigate",prefs.getString("energyRoot",HiveDirectFeed.DEFAULT_ENERGY_ROOT)?:HiveDirectFeed.DEFAULT_ENERGY_ROOT,HiveDirectFeed.energyPlaces.keys.mapNotNull{place->prefs.getString("energyTopic_$place",null)?.takeIf{it.isNotBlank()}?.let{place to it}}.toMap())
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
            @JavascriptInterface fun rotationSeconds()=prefs.getInt("rotationSeconds",60)
            @JavascriptInterface fun rotationPaused()=settingsOpen
        },"Hive")
        setContentView(panel)
        panel.loadUrl(origin)
        immersive()
    }
    private fun immersive(){window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE}
    override fun onWindowFocusChanged(hasFocus:Boolean){super.onWindowFocusChanged(hasFocus);if(hasFocus)immersive()}
    override fun onResume(){super.onResume();active=true;feed.start(config());if(::panel.isInitialized)panel.onResume()}
    override fun onPause(){active=false;feed.stop();if(::panel.isInitialized)panel.onPause();super.onPause()}
    override fun onDestroy(){dialog?.dismiss();feed.close();if(::panel.isInitialized){panel.removeJavascriptInterface("Hive");panel.destroy()};super.onDestroy()}
    @Deprecated("Deprecated in Java") override fun onBackPressed(){showSettings()}
    private fun showSettings(){
        if(dialog?.isShowing==true)return
        val c=config()
        fun dp(n:Int)=(n*resources.displayMetrics.density+0.5f).toInt()
        val d=Dialog(this,android.R.style.Theme_Material_NoActionBar_Fullscreen)
        dialog=d;settingsOpen=true
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(Color.rgb(10,16,23));setPadding(dp(12),dp(6),dp(12),dp(6))}
        fun title(t:String,size:Float)=TextView(this).apply{text=t;textSize=size;setTextColor(Color.rgb(64,239,160));setPadding(0,0,0,dp(3))}
        root.addView(title("ALIEN HIVE · CONFIGURAÇÃO",18f))
        val row=LinearLayout(this).apply{orientation=if(resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL}
        val scroll=ScrollView(this).apply{isFillViewport=true;isVerticalScrollBarEnabled=false;addView(row)}
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        fun column(label:String):LinearLayout{
            val p=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(7),dp(2),dp(7),dp(2));addView(title(label,13f))}
            if(row.orientation==LinearLayout.HORIZONTAL)row.addView(p,LinearLayout.LayoutParams(0,-2,1f)) else row.addView(p,LinearLayout.LayoutParams(-1,-2))
            return p
        }
        fun input(p:LinearLayout,label:String,value:String,type:Int=InputType.TYPE_CLASS_TEXT,hintValue:String=""):EditText{
            p.addView(TextView(this).apply{text=label;textSize=10f;setTextColor(Color.rgb(165,180,195));setSingleLine(true)})
            return EditText(this).apply{inputType=type;setSingleLine(true);textSize=12f;minHeight=dp(28);setPadding(dp(3),0,dp(3),0);setText(value);hint=hintValue;contentDescription=label;p.addView(this,LinearLayout.LayoutParams(-1,dp(30)))}
        }
        val a=column("LIGAÇÃO")
        val host=input(a,"Broker MQTT",c.host)
        val port=input(a,"Porta",c.port.toString(),InputType.TYPE_CLASS_NUMBER)
        val user=input(a,"Utilizador",c.user)
        val password=input(a,"Palavra-passe",c.password,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val tls=CheckBox(this).apply{text="TLS · certificado válido";textSize=11f;isChecked=c.tls;minHeight=dp(28);a.addView(this)}
        val b=column("HIVE / ENERGIA")
        val vision=input(b,"Prefixo Vision",c.visionPrefix)
        val rotation=input(b,"Rotação (s; 0 = desligada)",prefs.getInt("rotationSeconds",60).toString(),InputType.TYPE_CLASS_NUMBER)
        val energyRoot=input(b,"Prefixo energia",c.energyRoot)
        val overrideFields=linkedMapOf<String,EditText>()
        val labels=mapOf("geral" to "Geral","casa" to "Casa","mara" to "Casa Mara","anexos" to "Anexos","adega" to "Adega","solar" to "Solar","edp" to "EDP · tópico de potência")
        val p=column("TÓPICOS POR LOCAL")
        val q=column("TÓPICOS POR LOCAL · CONT.")
        for((i,place) in HiveDirectFeed.energyPlaces.keys.withIndex()){
            overrideFields[place]=input(if(i<4)p else q,labels.getValue(place),c.energyOverrides[place]?:"",hintValue=HiveDirectFeed.defaultEnergyTopic(c.energyRoot,place))
        }
        q.addView(TextView(this).apply{text="Vazio = tópico automático. Nos locais usa o prefixo; no EDP, o tópico completo em W.";textSize=10f;setTextColor(Color.LTGRAY)})
        energyRoot.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){overrideFields.forEach{(place,edit)->edit.hint=HiveDirectFeed.defaultEnergyTopic(s.toString().trim().trimEnd('/'),place)}}
            override fun afterTextChanged(s:android.text.Editable?){}
        })
        b.addView(TextView(this).apply{text="Sem TLS, usa apenas uma rede de confiança.";textSize=10f;setTextColor(Color.LTGRAY)})
        val buttons=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.END}
        val cancel=Button(this).apply{text="Cancelar";textSize=12f;setOnClickListener{d.dismiss()}}
        val save=Button(this).apply{text="Guardar e ligar";textSize=12f}
        buttons.addView(cancel);buttons.addView(save);root.addView(buttons)
        save.setOnClickListener{
            val h=host.text.toString().trim();val portValue=port.text.toString().toIntOrNull();val vp=vision.text.toString().trim();val er=energyRoot.text.toString().trim().trimEnd('/')
            val seconds=rotation.text.toString().toIntOrNull()
            fun validTopic(t:String)=t.length in 1..160&&t.matches(Regex("[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*"))
            if(seconds==null||(seconds!=0&&seconds !in 10..3600)){rotation.error="0 ou 10–3600";return@setOnClickListener}
            if(!validTopic(vp)){vision.error="Prefixo inválido";return@setOnClickListener}
            if(!validTopic(er)){energyRoot.error="Prefixo inválido";return@setOnClickListener}
            if(!h.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]{0,252}"))||portValue==null||portValue !in 1..65535){host.error="IP ou DNS e porta válida";return@setOnClickListener}
            val overrides=linkedMapOf<String,String>()
            for((place,edit) in overrideFields){val v=edit.text.toString().trim().trimEnd('/');if(v.isNotEmpty()){if(!validTopic(v)){edit.error="Tópico inválido";return@setOnClickListener};overrides[place]=v}}
            val newSettings=HiveDirectFeed.Settings(h,portValue,user.text.toString(),password.text.toString(),tls.isChecked,vp,er,overrides)
            val allPrefixes=HiveDirectFeed.energyPlaces.keys.map{overrides[it]?:HiveDirectFeed.defaultEnergyTopic(er,it)}
            if(allPrefixes.distinct().size!=allPrefixes.size){energyRoot.error="Tópicos duplicados";return@setOnClickListener}
            val editor=prefs.edit().putString("host",h).putInt("port",portValue).putString("user",newSettings.user).putString("password",newSettings.password).putBoolean("tls",newSettings.tls).putString("visionPrefix",vp).putString("energyRoot",er).putInt("rotationSeconds",seconds)
            HiveDirectFeed.energyPlaces.keys.forEach{place->if(overrides.containsKey(place))editor.putString("energyTopic_$place",overrides.getValue(place))else editor.remove("energyTopic_$place")}
            editor.apply();d.dismiss();if(active&&newSettings!=c)feed.start(newSettings)
        }
        d.setContentView(root)
        d.setOnDismissListener{settingsOpen=false;immersive()}
        d.show()
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        root.isFocusableInTouchMode=true;root.requestFocus()
    }
}
