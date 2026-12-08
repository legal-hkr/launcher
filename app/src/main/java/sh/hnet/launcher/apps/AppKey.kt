package sh.hnet.launcher.apps

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The profile an app belongs to, by type (LOGIKA §3.1). Files store this, never a user's serial number, so a work
 * profile set up again finds its icons again. [PRIVATE] exists only in memory: nothing from Private Space is ever
 * written to a file.
 */
@Serializable
enum class Profile {
    @SerialName("main") MAIN,
    @SerialName("work") WORK,
    @SerialName("private") PRIVATE,
}

/** One icon: a launcher activity ([component], "package/class") in a [profile]. An app with two launcher activities has two keys. */
@Serializable
data class AppKey(val component: String, val profile: Profile) {
    val packageName: String get() = component.substringBefore('/')
}

/** One app shortcut: its app's [packageName], its [id] there, and the [profile]. */
@Serializable
data class ShortcutKey(val packageName: String, val id: String, val profile: Profile)
