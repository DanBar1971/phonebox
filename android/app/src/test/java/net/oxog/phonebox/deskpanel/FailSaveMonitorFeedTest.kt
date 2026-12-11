package net.oxog.phonebox.deskpanel
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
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
}
