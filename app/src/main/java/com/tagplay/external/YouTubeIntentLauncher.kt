package com.tagplay.external

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.tagplay.domain.error.DomainResult
import com.tagplay.domain.error.Result
import com.tagplay.domain.error.TagPlayError
import com.tagplay.domain.error.TagPlayErrorCode
import com.tagplay.domain.youtube.YouTubeService

enum class YouTubeLaunchTarget {
    NATIVE_APP,
    BROWSER_FALLBACK,
}

data class YouTubeLaunchOutcome(
    val launchUrl: String,
    val target: YouTubeLaunchTarget,
    val targetPackage: String?,
)

fun interface IntentStarter {
    fun start(intent: Intent)
}

/**
 * Launches YouTube and YouTube Music links directly into the native apps (using manifest <queries>)
 * with playnext=1 for playlists, watch?v=<first>&list=<playlist> for YouTube Music,
 * and automatic browser fallback on ActivityNotFoundException.
 */
class YouTubeIntentLauncher(
    private val starter: IntentStarter,
) {
    constructor(context: Context) : this(IntentStarter { intent -> context.startActivity(intent) })

    fun buildDirectPlayUrl(
        service: YouTubeService,
        videoId: String?,
        playlistId: String?,
        startSeconds: Int? = null,
        fallbackRawUrl: String? = null,
    ): DomainResult<String> {
        val baseHost =
            if (service == YouTubeService.YOUTUBE_MUSIC) {
                "https://music.youtube.com"
            } else {
                "https://www.youtube.com"
            }

        val url =
            when {
                !videoId.isNullOrBlank() -> {
                    buildWatchUrl(baseHost, service, videoId, playlistId, startSeconds)
                }

                !playlistId.isNullOrBlank() -> {
                    val playNext = if (service == YouTubeService.YOUTUBE) "&playnext=1" else ""
                    "$baseHost/playlist?list=$playlistId$playNext"
                }

                !fallbackRawUrl.isNullOrBlank() && fallbackRawUrl.startsWith("https://") -> {
                    fallbackRawUrl
                }

                else -> {
                    null
                }
            }

        return if (url != null) {
            Result.Ok(url)
        } else {
            Result.Err(TagPlayError.of(TagPlayErrorCode.ERR_YT_INVALID_URL, "Missing valid YouTube target"))
        }
    }

    private fun buildWatchUrl(
        baseHost: String,
        service: YouTubeService,
        videoId: String,
        playlistId: String?,
        startSeconds: Int?,
    ): String {
        val params = mutableListOf("v=$videoId")
        if (!playlistId.isNullOrBlank()) {
            params += "list=$playlistId"
            if (service == YouTubeService.YOUTUBE) {
                params += "playnext=1"
            }
        }
        if (startSeconds != null && startSeconds > 0) {
            params += "t=$startSeconds"
        }
        return "$baseHost/watch?${params.joinToString("&")}"
    }

    fun launch(
        service: YouTubeService,
        videoId: String?,
        playlistId: String?,
        startSeconds: Int? = null,
        fallbackRawUrl: String? = null,
        preferNativeApp: Boolean = true,
    ): DomainResult<YouTubeLaunchOutcome> {
        val launchUrl =
            when (val built = buildDirectPlayUrl(service, videoId, playlistId, startSeconds, fallbackRawUrl)) {
                is Result.Ok -> built.value
                is Result.Err -> return built
            }

        val packageName =
            if (service == YouTubeService.YOUTUBE_MUSIC) {
                PACKAGE_YOUTUBE_MUSIC
            } else {
                PACKAGE_YOUTUBE
            }

        if (preferNativeApp) {
            val nativeIntent =
                Intent(Intent.ACTION_VIEW, launchUrl.toUri()).apply {
                    setPackage(packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            try {
                starter.start(nativeIntent)
                return Result.Ok(YouTubeLaunchOutcome(launchUrl, YouTubeLaunchTarget.NATIVE_APP, packageName))
            } catch (_: ActivityNotFoundException) {
                // Fall through cleanly to browser fallback
            }
        }

        val browserIntent =
            Intent(Intent.ACTION_VIEW, launchUrl.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        return try {
            starter.start(browserIntent)
            Result.Ok(YouTubeLaunchOutcome(launchUrl, YouTubeLaunchTarget.BROWSER_FALLBACK, null))
        } catch (ex: ActivityNotFoundException) {
            Result.Err(
                TagPlayError.of(
                    TagPlayErrorCode.ERR_YT_APP_NOT_INSTALLED,
                    "Neither $packageName nor a web browser can open $launchUrl: ${ex.message}",
                ),
            )
        }
    }

    companion object {
        const val PACKAGE_YOUTUBE = "com.google.android.youtube"
        const val PACKAGE_YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
    }
}
