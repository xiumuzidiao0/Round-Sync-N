package ca.pkay.rcloneexplorer.DualPane

import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.Items.SyncDirectionObject
import ca.pkay.rcloneexplorer.Items.Task
import ca.pkay.rcloneexplorer.RemoteConfig.SmbConfigUtils

enum class CopyVerb {
    COPY,
    UPLOAD,
    DOWNLOAD
}

enum class BackupStrategyOption {
    COPY,
    SYNC,
    BISYNC,
    MOVE
}

enum class QuickBackupValidationError {
    NO_REMOTE_ENDPOINT,
    SAME_ENDPOINT_AND_PATH,
    SMB_SERVER_ROOT_NOT_ALLOWED
}

data class QuickBackupDraft(
    val title: String,
    val sourceLabel: String,
    val targetLabel: String,
    val localPathField: String,
    val remoteItem: RemoteItem,
    val remotePathField: String,
    val sourceIsLocalField: Boolean,
    val isRemoteToRemote: Boolean
) {
    fun resolveDirection(strategy: BackupStrategyOption, reverseDirection: Boolean = false): Int {
        val effectiveSourceIsLocalField = if (reverseDirection) !sourceIsLocalField else sourceIsLocalField
        return when (strategy) {
            BackupStrategyOption.COPY -> if (effectiveSourceIsLocalField) {
                SyncDirectionObject.COPY_LOCAL_TO_REMOTE
            } else {
                SyncDirectionObject.COPY_REMOTE_TO_LOCAL
            }
            BackupStrategyOption.SYNC -> if (effectiveSourceIsLocalField) {
                SyncDirectionObject.SYNC_LOCAL_TO_REMOTE
            } else {
                SyncDirectionObject.SYNC_REMOTE_TO_LOCAL
            }
            BackupStrategyOption.MOVE -> if (effectiveSourceIsLocalField) {
                SyncDirectionObject.MOVE_LOCAL_TO_REMOTE
            } else {
                SyncDirectionObject.MOVE_REMOTE_TO_LOCAL
            }
            BackupStrategyOption.BISYNC -> SyncDirectionObject.SYNC_BIDIRECTIONAL_INITIAL
        }
    }

    fun buildTask(
        titleOverride: String,
        strategy: BackupStrategyOption,
        wifiOnly: Boolean,
        reverseDirection: Boolean = false
    ): Task {
        val task = Task(0L)
        task.title = titleOverride.trim().ifEmpty { title }
        task.localPath = localPathField
        task.remoteId = remoteItem.name
        task.remoteType = remoteItem.type
        task.remotePath = remotePathField
        task.direction = resolveDirection(strategy, reverseDirection)
        task.wifionly = wifiOnly
        return task
    }
}

data class QuickBackupPlanResult(
    val draft: QuickBackupDraft? = null,
    val error: QuickBackupValidationError? = null
)

object DualPaneTransferPlanner {

    @JvmStatic
    fun resolveCopyVerb(source: PaneSource, target: PaneSource): CopyVerb {
        return when {
            source is PaneSource.Local && target is PaneSource.Remote -> CopyVerb.UPLOAD
            source is PaneSource.Remote && target is PaneSource.Local -> CopyVerb.DOWNLOAD
            else -> CopyVerb.COPY
        }
    }

    /**
     * Formats MT-Manager-style directional action text:
     * - Active LEFT pane -> `label ->`
     * - Active RIGHT pane -> `<- label`
     */
    @JvmStatic
    fun formatDirectionalLabel(activeSide: PaneSide, baseLabel: String): String {
        return if (activeSide == PaneSide.LEFT) {
            "$baseLabel ->"
        } else {
            "<- $baseLabel"
        }
    }

    @JvmStatic
    fun conflictFlags(policy: TransferConflictPolicy): List<String> {
        return when (policy) {
            TransferConflictPolicy.OVERWRITE -> emptyList()
            TransferConflictPolicy.SKIP_EXISTING -> listOf("--ignore-existing")
            TransferConflictPolicy.UPDATE_NEWER -> listOf("--update")
        }
    }

    /**
     * Plans a saved Round-Sync backup/sync Task from the two active pane locations
     * (optionally scoped to a specific selected folder [selectedSourceFolder] in [sourceLocation]).
     *
     * Supports both:
     * - Local ↔ Remote (standard Round-Sync task)
     * - Remote A ↔ Remote B (cloud-to-cloud rclone task where `Task.localPath` stores the source rclone spec)
     */
    @JvmStatic
    fun planQuickBackupTask(
        sourceLocation: PaneLocation,
        targetLocation: PaneLocation,
        selectedSourceFolder: PaneEntry.Item? = null,
        selectedTargetFolder: PaneEntry.Item? = null,
        localRemotePrefixProvider: (RemoteItem) -> String = { "" }
    ): QuickBackupPlanResult {
        val effectiveSource = if (selectedSourceFolder != null && selectedSourceFolder.isDir) {
            sourceLocation.copy(path = selectedSourceFolder.path)
        } else {
            sourceLocation
        }
        val effectiveTarget = if (selectedTargetFolder != null && selectedTargetFolder.isDir) {
            targetLocation.copy(path = selectedTargetFolder.path)
        } else {
            targetLocation
        }

        val src = effectiveSource.source
        val dst = effectiveTarget.source

        if (src is PaneSource.Remote && SmbConfigUtils.isAtSmbServerRoot(src.remoteItem, effectiveSource.path)) {
            return QuickBackupPlanResult(error = QuickBackupValidationError.SMB_SERVER_ROOT_NOT_ALLOWED)
        }
        if (dst is PaneSource.Remote && SmbConfigUtils.isAtSmbServerRoot(dst.remoteItem, effectiveTarget.path)) {
            return QuickBackupPlanResult(error = QuickBackupValidationError.SMB_SERVER_ROOT_NOT_ALLOWED)
        }

        if (src.sameEndpointAs(dst) && effectiveSource.displayPath() == effectiveTarget.displayPath()) {
            return QuickBackupPlanResult(error = QuickBackupValidationError.SAME_ENDPOINT_AND_PATH)
        }

        return when {
            src is PaneSource.Local && dst is PaneSource.Remote -> {
                val remotePath = normalizeTaskRemotePath(dst.remoteItem, effectiveTarget)
                val targetName = if (effectiveTarget.isAtRoot()) {
                    dst.remoteItem.displayName
                } else {
                    "${dst.remoteItem.displayName}/${effectiveTarget.shortFolderName()}"
                }
                val title = "${effectiveSource.shortFolderName()} → $targetName"
                QuickBackupPlanResult(
                    draft = QuickBackupDraft(
                        title = title,
                        sourceLabel = "${src.displayName}: ${effectiveSource.path}",
                        targetLabel = "${dst.remoteItem.displayName}: ${effectiveTarget.displayPath()}",
                        localPathField = effectiveSource.path,
                        remoteItem = dst.remoteItem,
                        remotePathField = remotePath,
                        sourceIsLocalField = true,
                        isRemoteToRemote = false
                    )
                )
            }
            src is PaneSource.Remote && dst is PaneSource.Local -> {
                val remotePath = normalizeTaskRemotePath(src.remoteItem, effectiveSource)
                val sourceName = if (effectiveSource.isAtRoot()) {
                    src.remoteItem.displayName
                } else {
                    "${src.remoteItem.displayName}/${effectiveSource.shortFolderName()}"
                }
                val title = "$sourceName → ${effectiveTarget.shortFolderName()}"
                QuickBackupPlanResult(
                    draft = QuickBackupDraft(
                        title = title,
                        sourceLabel = "${src.remoteItem.displayName}: ${effectiveSource.displayPath()}",
                        targetLabel = "${dst.displayName}: ${effectiveTarget.path}",
                        localPathField = effectiveTarget.path,
                        remoteItem = src.remoteItem,
                        remotePathField = remotePath,
                        sourceIsLocalField = false,
                        isRemoteToRemote = false
                    )
                )
            }
            src is PaneSource.Remote && dst is PaneSource.Remote -> {
                val srcSpec = DualPanePathResolver.toRcloneSpec(
                    effectiveSource,
                    null,
                    localRemotePrefixProvider(src.remoteItem)
                )
                val dstRemotePath = normalizeTaskRemotePath(dst.remoteItem, effectiveTarget)
                val srcName = if (effectiveSource.isAtRoot()) {
                    src.remoteItem.displayName
                } else {
                    "${src.remoteItem.displayName}/${effectiveSource.shortFolderName()}"
                }
                val dstName = if (effectiveTarget.isAtRoot()) {
                    dst.remoteItem.displayName
                } else {
                    "${dst.remoteItem.displayName}/${effectiveTarget.shortFolderName()}"
                }
                val title = "$srcName → $dstName"
                QuickBackupPlanResult(
                    draft = QuickBackupDraft(
                        title = title,
                        sourceLabel = "${src.remoteItem.displayName}: ${effectiveSource.displayPath()}",
                        targetLabel = "${dst.remoteItem.displayName}: ${effectiveTarget.displayPath()}",
                        localPathField = srcSpec,
                        remoteItem = dst.remoteItem,
                        remotePathField = dstRemotePath,
                        sourceIsLocalField = true,
                        isRemoteToRemote = true
                    )
                )
            }
            else -> QuickBackupPlanResult(error = QuickBackupValidationError.NO_REMOTE_ENDPOINT)
        }
    }

    private fun normalizeTaskRemotePath(remote: RemoteItem, location: PaneLocation): String {
        val remoteRoot = "//${remote.name}"
        return when {
            location.path.isEmpty() || location.path == remoteRoot -> remoteRoot
            location.startAtRoot && !location.path.startsWith("/") -> "/${location.path}"
            else -> location.path
        }
    }
}
