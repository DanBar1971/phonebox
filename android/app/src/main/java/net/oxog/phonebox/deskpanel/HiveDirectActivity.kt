package net.oxog.phonebox.deskpanel

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.method.PasswordTransformationMethod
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
        prefs.getString("user","")?:"",prefs.getString("password","")?:"",prefs.getBoolean("tls",false),prefs.getString("visionPrefix","frigate")?:"frigate",prefs.getString("energyRoot",HiveDirectFeed.DEFAULT_ENERGY_ROOT)?:HiveDirectFeed.DEFAULT_ENERGY_ROOT,HiveDirectFeed.energyPlaces.keys.mapNotNull{place->prefs.getString("energyTopic_$place",null)?.takeIf{it.isNotBlank()}?.let{HiveDirectFeed.migrateTopic(place,it)}?.let{place to it}}.toMap())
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
        val green=Color.rgb(64,239,160)
        val textColor=Color.rgb(234,241,247)
        val muted=Color.rgb(164,179,194)
        fun frame(fill:Int,stroke:Int):GradientDrawable=GradientDrawable().apply{setColor(fill);setStroke(dp(1),stroke);cornerRadius=dp(8).toFloat()}
        val d=object:Dialog(this,android.R.style.Theme_Material_NoActionBar_Fullscreen){
            override fun onWindowFocusChanged(hasFocus:Boolean){
                super.onWindowFocusChanged(hasFocus)
                if(hasFocus)window?.decorView?.systemUiVisibility=View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            }
        }
        dialog=d;settingsOpen=true
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(Color.rgb(10,16,23));setPadding(dp(12),dp(6),dp(12),dp(6));fitsSystemWindows=true}
        fun title(t:String,size:Float)=TextView(this).apply{text=t;textSize=size;setTextColor(green);setPadding(0,0,0,dp(3))}
        root.addView(title("ALIEN HIVE · CONFIGURAÇÃO",18f))
        val tabs=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        root.addView(tabs)
        val body=FrameLayout(this)
        root.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        val landscape=resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
        fun page():Pair<ScrollView,LinearLayout>{
            val row=LinearLayout(this).apply{orientation=if(landscape)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL}
            val sc=ScrollView(this).apply{isFillViewport=true;isVerticalScrollBarEnabled=false;addView(row)}
            body.addView(sc,FrameLayout.LayoutParams(-1,-1))
            return sc to row
        }
        val (linkPage,linkRow)=page()
        val (topicPage,topicRow)=page()
        fun button(label:String)=Button(this).apply{text=label;textSize=14f;isAllCaps=false;setTextColor(textColor);minHeight=0;minimumHeight=0;setPadding(dp(10),dp(4),dp(10),dp(4));background=frame(Color.rgb(22,32,43),Color.rgb(58,78,94))}
        val linkTab=button("Ligação e HIVE")
        val topicTab=button("Tópicos de energia")
        listOf(linkTab,topicTab).forEach{b->tabs.addView(b,LinearLayout.LayoutParams(0,dp(36),1f).apply{setMargins(dp(3),0,dp(3),dp(5))})}
        fun showPage(topics:Boolean){
            linkPage.visibility=if(topics)View.GONE else View.VISIBLE
            topicPage.visibility=if(topics)View.VISIBLE else View.GONE
            linkTab.setTextColor(if(topics)textColor else green);topicTab.setTextColor(if(topics)green else textColor)
        }
        linkTab.setOnClickListener{showPage(false)}
        topicTab.setOnClickListener{showPage(true)}
        fun column(row:LinearLayout,label:String):LinearLayout{
            val p=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(9),dp(3),dp(9),dp(3));background=frame(Color.rgb(16,24,34),Color.rgb(43,58,71));addView(title(label,14f))}
            val lp=if(landscape)LinearLayout.LayoutParams(0,-2,1f) else LinearLayout.LayoutParams(-1,-2)
            lp.setMargins(dp(3),dp(2),dp(3),dp(4));row.addView(p,lp)
            return p
        }
        fun input(p:LinearLayout,label:String,value:String,type:Int=InputType.TYPE_CLASS_TEXT,hintValue:String=""):EditText{
            p.addView(TextView(this).apply{text=label;textSize=12f;setTextColor(muted);setSingleLine(true);setPadding(0,dp(3),0,dp(2))})
            return EditText(this).apply{
                setSingleLine(true);inputType=type
                if(type and InputType.TYPE_MASK_VARIATION==InputType.TYPE_TEXT_VARIATION_PASSWORD)transformationMethod=PasswordTransformationMethod.getInstance()
                textSize=15f;setTextColor(textColor);setHintTextColor(muted);minHeight=dp(38);setPadding(dp(9),dp(2),dp(9),dp(2))
                background=frame(Color.rgb(9,15,22),Color.rgb(57,77,92))
                setOnFocusChangeListener{_,focused->background=frame(Color.rgb(9,15,22),if(focused)green else Color.rgb(57,77,92))}
                setText(value);hint=hintValue;contentDescription=label
                p.addView(this,LinearLayout.LayoutParams(-1,dp(40)))
            }
        }
        val a=column(linkRow,"BROKER MQTT")
        val host=input(a,"IP ou DNS",c.host)
        val port=input(a,"Porta",c.port.toString(),InputType.TYPE_CLASS_NUMBER)
        val user=input(a,"Utilizador",c.user)
        val password=input(a,"Palavra-passe",c.password,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val b=column(linkRow,"HIVE / ENERGIA")
        val vision=input(b,"Prefixo Vision",c.visionPrefix)
        val rotation=input(b,"Rotação (segundos; 0 = desligada)",prefs.getInt("rotationSeconds",60).toString(),InputType.TYPE_CLASS_NUMBER)
        val energyRoot=input(b,"Prefixo energia",c.energyRoot)
        val tls=CheckBox(this).apply{text="TLS · certificado válido";textSize=13f;isChecked=c.tls;b.addView(this)}
        b.addView(TextView(this).apply{text="Sem TLS, as credenciais circulam sem cifragem. Usa uma rede de confiança.";textSize=12f;setTextColor(muted)})
        val overrideFields=linkedMapOf<String,EditText>()
        val labels=mapOf("geral" to "Geral","casa" to "Casa","mara" to "Casa Mara","anexos" to "Anexos","adega" to "Adega","solar" to "Solar Total","edp" to "EDP · potência (W)")
        val p=column(topicRow,"CONSUMO")
        val q=column(topicRow,"ADEGA / SOLAR / EDP")
        for((i,place) in HiveDirectFeed.energyPlaces.keys.withIndex()){
            overrideFields[place]=input(if(i<4)p else q,labels.getValue(place),c.energyOverrides[place]?:"",hintValue=HiveDirectFeed.defaultEnergyTopic(c.energyRoot,place))
        }
        q.addView(TextView(this).apply{text="Vazio = automático. Solar aceita watts, power e potencia. EDP usa tópico completo de potência; corrente estimada a 230 V.";textSize=12f;setTextColor(muted);setPadding(0,dp(6),0,0)})
        energyRoot.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){overrideFields.forEach{(place,edit)->edit.hint=HiveDirectFeed.defaultEnergyTopic(s.toString().trim().trimEnd('/'),place)}}
            override fun afterTextChanged(s:android.text.Editable?){}
        })
        val buttons=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.END;setPadding(0,dp(5),0,0)}
        val cancel=button("Cancelar").apply{setOnClickListener{d.dismiss()}}
        val save=button("Guardar e ligar").apply{setTextColor(green);background=frame(Color.rgb(15,49,39),green)}
        buttons.addView(cancel,LinearLayout.LayoutParams(dp(110),dp(42)).apply{rightMargin=dp(8)})
        buttons.addView(save,LinearLayout.LayoutParams(dp(154),dp(42)));root.addView(buttons)
        fun invalid(edit:EditText,msg:String,topics:Boolean=false){showPage(topics);edit.requestFocus();edit.error=msg}
        save.setOnClickListener{
            val h=host.text.toString().trim();val portValue=port.text.toString().toIntOrNull();val vp=vision.text.toString().trim();val er=energyRoot.text.toString().trim().trimEnd('/')
            val seconds=rotation.text.toString().toIntOrNull()
            fun validTopic(t:String)=t.length in 1..160&&t.matches(Regex("[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*"))
            if(seconds==null||(seconds!=0&&seconds !in 10..3600)){invalid(rotation,"0 ou 10–3600");return@setOnClickListener}
            if(!validTopic(vp)){invalid(vision,"Prefixo inválido");return@setOnClickListener}
            if(!validTopic(er)){invalid(energyRoot,"Prefixo inválido");return@setOnClickListener}
            if(!h.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]{0,252}"))||portValue==null||portValue !in 1..65535){invalid(host,"IP ou DNS e porta válida");return@setOnClickListener}
            val overrides=linkedMapOf<String,String>()
            for((place,edit) in overrideFields){val v=edit.text.toString().trim().trimEnd('/');if(v.isNotEmpty()){if(!validTopic(v)){invalid(edit,"Tópico inválido",true);return@setOnClickListener};HiveDirectFeed.migrateTopic(place,v)?.let{overrides[place]=it}}}
            val newSettings=HiveDirectFeed.Settings(h,portValue,user.text.toString(),password.text.toString(),tls.isChecked,vp,er,overrides)
            val allPrefixes=HiveDirectFeed.energyPlaces.keys.map{overrides[it]?:HiveDirectFeed.defaultEnergyTopic(er,it)}
            if(allPrefixes.distinct().size!=allPrefixes.size){invalid(energyRoot,"Tópicos duplicados");return@setOnClickListener}
            val editor=prefs.edit().putString("host",h).putInt("port",portValue).putString("user",newSettings.user).putString("password",newSettings.password).putBoolean("tls",newSettings.tls).putString("visionPrefix",vp).putString("energyRoot",er).putInt("rotationSeconds",seconds)
            HiveDirectFeed.energyPlaces.keys.forEach{place->if(overrides.containsKey(place))editor.putString("energyTopic_$place",overrides.getValue(place))else editor.remove("energyTopic_$place")}
            editor.apply();d.dismiss();if(active&&newSettings!=c)feed.start(newSettings)
        }
        showPage(false)
        d.setContentView(root)
        d.setOnDismissListener{settingsOpen=false;immersive()}
        d.show()
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        root.isFocusableInTouchMode=true;root.requestFocus()
    }
}
