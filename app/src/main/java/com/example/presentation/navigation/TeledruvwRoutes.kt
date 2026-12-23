package com.example.presentation.navigation

import kotlinx.serialization.Serializable

@Serializable
data object SplashRoute

@Serializable
data object LoginApiCredentialsRoute

@Serializable
data object LoginPhoneRoute

@Serializable
data object LoginCodeRoute

@Serializable
data object LoginPasswordRoute

@Serializable
data class HomeRoute(val openNewFolder: Boolean = false)

@Serializable
data object AllGroupsRoute

@Serializable
data class FolderDetailRoute(val accountId: Long, val chatId: Long)

@Serializable
data class MediaViewerRoute(
    val accountId: Long,
    val chatId: Long,
    val messageId: Long,
    val filterCategory: String = "ALL",
    val sortOption: String = "DATE_DESC",
    val searchQuery: String = ""
)

@Serializable
data class VideoPlayerRoute(val localPath: String, val title: String)

@Serializable
data object TransfersRoute

@Serializable
data object FavoritesRoute

@Serializable
data object ContactsRoute

@Serializable
data object SettingsRoute
