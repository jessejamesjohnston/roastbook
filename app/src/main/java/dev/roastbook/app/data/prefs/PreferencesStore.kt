package dev.roastbook.app.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** A preferences file whose reads never overlap its writes ([oneAtATime]). */
fun preferencesStore(file: () -> File): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = oneAtATime(), produceFile = file)

/**
 * Where a DataStore does its work, one piece at a time.
 *
 * DataStore gives a file its next version number before it has written it. A screen that opens during
 * the write, on another thread, reads the old values under the new number, takes the new values for
 * ones it has already seen, and keeps showing the old ones until the next change. Reading and writing
 * by turns leaves no such moment.
 */
internal fun oneAtATime(): CoroutineScope = CoroutineScope(Dispatchers.IO.limitedParallelism(1) + SupervisorJob())
