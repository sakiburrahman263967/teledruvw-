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
data class FolderDetailRoute(val accountId: Long, val chatId: Long)

@Serializable
data class ImageViewerRoute(val accountId: Long, val chatId: Long, val messageId: Long)

@Serializable
data class VideoPlayerRoute(val localPath: String, val title: String)

@Serializable
data object TransfersRoute

@Serializable
data object FavoritesRoute

@Serializable
data object SettingsRoute
