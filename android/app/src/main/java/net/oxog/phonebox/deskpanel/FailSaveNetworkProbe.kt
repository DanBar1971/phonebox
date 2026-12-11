package net.oxog.phonebox.deskpanel

import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Bounded ICMP ping plus independent TCP connection. No MQTT publishes. */
internal object FailSaveNetworkProbe {
    fun run(host:String,port:Int):JSONObject {
        val out=JSONObject().put("target",host+":"+port).put("running",false)
        if(!host.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]{0,252}"))||port !in 1..65535)
            return out.put("ping","Configuração inválida").put("tcp","Configuração inválida")
        val pool=Executors.newSingleThreadExecutor()
        val ping=pool.submit<JSONObject>{
            var process:Process?=null
            try{
                val p=ProcessBuilder("/system/bin/ping","-c","3","-W","2",host).redirectErrorStream(true).start()
                process=p
                // The command is bounded by count and per-packet deadline; the caller also enforces a deadline.
                val output=p.inputStream.bufferedReader().use{it.readText()}.take(4000)
                val code=p.waitFor()
                JSONObject().put("ping",if(code==0)"OK" else if(code==1)"Sem resposta ICMP" else "Ping indisponível/erro").put("ping_output",output)
            }catch(e:Exception){JSONObject().put("ping","Ping indisponível").put("ping_output",e.javaClass.simpleName)}
            finally{process?.destroy()}
        }
        try{
            val start=System.nanoTime()
            Socket().use{socket->
                socket.connect(InetSocketAddress(host,port),4000)
                out.put("tcp","OK").put("tcp_ms",(System.nanoTime()-start)/1000000)
                    .put("local_ip",socket.localAddress.hostAddress)
                    .put("remote_ip",socket.inetAddress.hostAddress)
            }
        }catch(e:Exception){out.put("tcp","FALHOU").put("tcp_error",e.javaClass.simpleName)}
        try{
            val p=ping.get(9,TimeUnit.SECONDS)
            out.put("ping",p.optString("ping")).put("ping_output",p.optString("ping_output"))
        }catch(e:Exception){ping.cancel(true);out.put("ping","Sem resultado").put("ping_output","Tempo limite ou ping indisponível")}
        finally{pool.shutdownNow()}
        return out
    }
}
