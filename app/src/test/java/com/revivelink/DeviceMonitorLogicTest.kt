package com.revivelink

import com.revivelink.data.DeviceLiveStatus
import com.revivelink.data.MonitorLogic
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceMonitorLogicTest {

    private fun status(online: Boolean, neverSeen: Boolean = false) = DeviceLiveStatus(
        ip = "192.168.43.178", port = 5555, name = "itel",
        online = online, lastChangeMs = 0L, lastCheckMs = 0L, neverSeen = neverSeen
    )

    @Test
    fun offlineToOnline_triggersCameOnline() {
        assertEquals(MonitorLogic.EVENT_CAME_ONLINE, MonitorLogic.evaluate(status(false), status(true)))
    }

    @Test
    fun onlineToOffline_triggersWentOffline() {
        assertEquals(MonitorLogic.EVENT_WENT_OFFLINE, MonitorLogic.evaluate(status(true), status(false)))
    }

    @Test
    fun unchangedState_noEvent() {
        assertEquals(MonitorLogic.EVENT_NONE, MonitorLogic.evaluate(status(true), status(true)))
        assertEquals(MonitorLogic.EVENT_NONE, MonitorLogic.evaluate(status(false), status(false)))
    }

    @Test
    fun firstEverCheck_neverTriggersAutoConnect() {
        assertEquals(MonitorLogic.EVENT_NONE, MonitorLogic.evaluate(null, status(true)))
        assertEquals(MonitorLogic.EVENT_NONE, MonitorLogic.evaluate(status(true, neverSeen = true), status(true)))
    }
}
