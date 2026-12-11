package net.oxog.phonebox.deskpanel
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import java.util.TimeZone
class FailSaveMonitorFeedTest {
    private val stamp="2026-01-01T00:00:00+00:00"
    private val now=1767225600L
    @Test fun timestampAndFreshness(){
        val raw="""{"schema":"failsave-mqtt-v1","timestamp":"$stamp","online":true}"""
        assertNotNull(FailSaveMonitorFeed.valid(raw,"failsave-mqtt-v1",now))
        assertNull(FailSaveMonitorFeed.valid(raw,"failsave-mqtt-v1",now+121))
        assertNull(FailSaveMonitorFeed.valid(raw,"failsave-mqtt-v1",now-11))
        assertNull(FailSaveMonitorFeed.valid(raw,"failsave-alarm-v1",now))
    }
    @Test fun retainedOldAlarmCannotOverrideHeartbeat(){
        val sample=JSONObject("""{"timestamp":"$stamp","alerts":{"state":"clear","active":false}}""")
        val event=JSONObject("""{"timestamp":"2025-12-31T23:59:30+00:00","state":"active","active":true}""")
        assertEquals("clear",FailSaveMonitorFeed.alarmState(sample,event,now)?.optString("state"))
        assertNull(FailSaveMonitorFeed.alarmState(null,event,now+121))
    }
    @Test fun newerAlarmWins(){
        val sample=JSONObject("""{"timestamp":"$stamp","alerts":{"state":"clear","active":false}}""")
        val event=JSONObject("""{"timestamp":"2026-01-01T00:00:01+00:00","state":"active","active":true}""")
        assertEquals("active",FailSaveMonitorFeed.alarmState(sample,event,now+1)?.optString("state"))
    }
    @Test fun baseTopicJsonWithoutOptionalTopics(){
        val port=System.getenv("HIVE_TEST_BROKER")?.toIntOrNull()
        org.junit.Assume.assumeTrue(port!=null)
        val topic="test/failsave/"+UUID.randomUUID()
        val publisher=MqttClient("tcp://127.0.0.1:"+port,"test-"+UUID.randomUUID().toString().take(12),MemoryPersistence())
        val feed=FailSaveMonitorFeed()
        try{
            publisher.connect()
            val ts=SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US).apply{timeZone=TimeZone.getTimeZone("UTC")}.format(Date())
            val raw=JSONObject().put("schema","failsave-mqtt-v1").put("timestamp",ts).put("online",true)
                .put("alerts",JSONObject().put("engine_active",true).put("state","clear").put("active",false).put("count",0))
                .put("ups_raspberry",JSONObject().put("available",true).put("battery_percent_estimated",100).put("voltage_v",JSONObject.NULL))
                .put("datacenter_environment",JSONObject().put("available",true).put("temperature_c",18.0)).toString()
            publisher.publish(topic,MqttMessage(raw.toByteArray()).apply{qos=1;isRetained=true})
            feed.start(FailSaveMonitorFeed.Settings("127.0.0.1",port!!,"","",false,topic))
            fun await(predicate:(JSONObject)->Boolean):JSONObject{
                repeat(100){val s=JSONObject(feed.snapshot());if(predicate(s))return s;Thread.sleep(100)}
                throw AssertionError(feed.snapshot())
            }
            val s=await{it.optString("status")=="NO_AVAILABILITY"&&it.optLong("base_accepted")>0}
            assertEquals(18.0,s.getJSONObject("sample").getJSONObject("datacenter_environment").getDouble("temperature_c"),0.01)
            assertEquals(raw,feed.rawJson())
            assertTrue(s.getBoolean("base_retained"))
            assertTrue(s.getBoolean("connack"))
            publisher.publish(topic+"/availability",MqttMessage("online".toByteArray()))
            await{it.optString("status")=="ONLINE"}
            publisher.publish(topic,MqttMessage("bad json".toByteArray()))
            val bad=await{it.optString("base_result")=="JSON inválido"}
            assertEquals(1L,bad.getLong("base_accepted"))
            assertEquals("bad json",feed.rawJson())
            publisher.publish(topic+"/availability",MqttMessage("offline".toByteArray()))
            await{it.optString("status")=="OFFLINE"&&it.isNull("sample")}
        }finally{feed.close();runCatching{publisher.disconnect()};runCatching{publisher.close()}}
    }
}
