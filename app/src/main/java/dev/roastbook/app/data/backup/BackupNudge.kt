package dev.roastbook.app.data.backup

/** What the History banner should say about backups, if anything. */
sealed class BackupNudge {
    /** The chosen folder is gone or refuses backups, and was forgotten: backups are off until a folder is chosen. */
    object Off : BackupNudge()
    /** Coffees exist but no folder was ever chosen. */
    object NoFolder : BackupNudge()
    /** A folder is chosen but no backup has finished yet (says "not backed up yet", not a day count). */
    object NeverBackedUp : BackupNudge()
    /** A folder exists but the newest successful backup is older than the threshold. */
    data class Stale(val days: Int) : BackupNudge()

    companion object {
        const val STALE_AFTER_DAYS = 3
        private const val DAY = 24L * 60 * 60 * 1000

        fun compute(state: BackupState, coffeeCount: Int, now: Long): BackupNudge? {
            if (coffeeCount == 0) return null
            if (state.off != null) return Off
            if (state.folderUri == null) return NoFolder
            val last = state.lastBackupAt ?: return NeverBackedUp
            val days = daysSince(last, now)
            return if (days >= STALE_AFTER_DAYS) Stale(days) else null
        }

        /**
         * Whether Settings should say that backups keep failing. A failure usually passes by the next
         * daily run, so one says nothing while the newest backup is recent. With no backup at all there
         * is nothing to fall back on, and the first failure is worth saying.
         */
        fun failingForDays(state: BackupState, now: Long): Boolean =
            state.lastError != null && (state.lastBackupAt == null || daysSince(state.lastBackupAt, now) >= STALE_AFTER_DAYS)

        private fun daysSince(at: Long, now: Long): Int = ((now - at) / DAY).toInt()
    }
}
