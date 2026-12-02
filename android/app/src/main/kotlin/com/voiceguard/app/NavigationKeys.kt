package com.voiceguard.app

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute : NavKey

@Serializable data object LiveResultRoute : NavKey

@Serializable data object LinkCheckRoute : NavKey

@Serializable data object ReportRoute : NavKey

@Serializable data object HistoryRoute : NavKey

@Serializable data object SettingsRoute : NavKey

@Serializable data object PermissionsDataRoute : NavKey

@Serializable data object RecordingDetailsRoute : NavKey
