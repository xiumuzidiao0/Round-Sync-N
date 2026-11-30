package ca.pkay.rcloneexplorer.Items

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskAndTriggerSerializationTest {

    @Test
    fun legacyTaskJsonDeserializesWithSafeDefaultsAndRoundTripsNewFields() {
        val legacyJson = """
            {
              "id": 3,
              "title": "Legacy Sync",
              "remoteId": "mywebdav",
              "remoteType": 10,
              "remotePath": "Backup",
              "localPath": "/storage/emulated/0/Backup",
              "direction": 1,
              "md5sum": true,
              "wifionly": true,
              "deleteExcluded": false
            }
        """.trimIndent()

        val legacyTask = Task.fromString(legacyJson)
        assertEquals(3L, legacyTask.id)
        assertEquals("Legacy Sync", legacyTask.title)
        assertEquals(Task.OVERWRITE_DEFAULT, legacyTask.overwriteMode)
        assertEquals(Task.CONFLICT_RESOLVE_NONE, legacyTask.conflictResolve)
        assertEquals(Task.CONFLICT_LOSER_NUM, legacyTask.conflictLoser)
        assertEquals(Task.TASK_TRANSFERS_DEFAULT, legacyTask.transfers)
        assertFalse(legacyTask.dryRun)
        assertEquals("", legacyTask.backupDir)
        assertEquals("", legacyTask.bwLimit)
        assertEquals(0L, legacyTask.lastRunTime)
        assertEquals(Task.LAST_RUN_NONE, legacyTask.lastRunStatus)
        assertEquals(0, legacyTask.lastRunTransferred)
        assertEquals(0L, legacyTask.lastRunBytes)
        assertEquals(0L, legacyTask.lastRunDurationMs)

        val modernTask = Task(7L).apply {
            title = "Bisync Docs"
            remoteId = "openlist"
            remoteType = RemoteItem.OPENLIST
            remotePath = "Docs"
            localPath = "/storage/emulated/0/Docs"
            direction = SyncDirectionObject.SYNC_BIDIRECTIONAL
            overwriteMode = Task.OVERWRITE_UPDATE_NEWER
            conflictResolve = Task.CONFLICT_RESOLVE_LARGER
            conflictLoser = Task.CONFLICT_LOSER_PATHNAME
            transfers = 8
            dryRun = true
            backupDir = "openlist:_trash"
            bwLimit = "5M:10M"
            lastRunTime = 1_700_000_000_000L
            lastRunStatus = Task.LAST_RUN_SUCCESS
            lastRunTransferred = 42
            lastRunBytes = 1_048_576L
            lastRunDurationMs = 12_345L
        }
        val restored = Task.fromString(modernTask.toJsonString())
        assertEquals(modernTask, restored)
        assertEquals("5M:10M", restored.bwLimit)
        assertEquals(1_700_000_000_000L, restored.lastRunTime)
        assertEquals(Task.LAST_RUN_SUCCESS, restored.lastRunStatus)
        assertEquals(42, restored.lastRunTransferred)
        assertEquals(1_048_576L, restored.lastRunBytes)
        assertEquals(12_345L, restored.lastRunDurationMs)
    }

    @Test
    fun legacyTriggerJsonDeserializesWithSafeDefaultsAndRoundTripsEventFields() {
        val legacyJson = """
            {
              "id": 9,
              "title": "Morning Sync",
              "isEnabled": true,
              "weekdays": 127,
              "time": 480,
              "triggerTarget": 3,
              "type": 0
            }
        """.trimIndent()

        val legacyTrigger = Trigger.fromString(legacyJson)
        assertEquals(9L, legacyTrigger.id)
        assertEquals(Trigger.TRIGGER_TYPE_SCHEDULE, legacyTrigger.type)
        assertFalse(legacyTrigger.isEventTrigger())
        assertEquals("", legacyTrigger.wifiSsid)
        assertFalse(legacyTrigger.requireCharging)
        assertEquals("", legacyTrigger.watchPath)
        assertEquals(Trigger.DEFAULT_DEBOUNCE_SECONDS, legacyTrigger.debounceSeconds)

        val eventTrigger = Trigger(12L).apply {
            title = "Watch Photos"
            isEnabled = true
            triggerTarget = 7L
            type = Trigger.TRIGGER_TYPE_FILE_CHANGE
            wifiSsid = "HomeWiFi, Office5G"
            requireCharging = true
            watchPath = "/storage/emulated/0/DCIM"
            debounceSeconds = 60
        }
        assertTrue(eventTrigger.isEventTrigger())
        val restored = Trigger.fromString(eventTrigger.toJsonString())
        assertEquals(eventTrigger, restored)
    }
}
