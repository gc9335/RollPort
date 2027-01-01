package studio.rollport

import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class StartTab { ALL, MONTH, DAY }

/** Device preferences only. An active live import or camera connection is never restored from here. */
@Stable
class RollPreferences internal constructor(
    values: Map<String, *>,
    private val write: (String, String) -> Unit,
    onAutoConnect: (Boolean) -> Unit
) {
    internal constructor(prefs: SharedPreferences, onAutoConnect: (Boolean) -> Unit) :
        this(prefs.all, { key, value -> prefs.edit().putString(key, value).apply() }, onAutoConnect)

    var startTab by option("start_tab", StartTab.entries.find { it.name == values["start_tab"] } ?: StartTab.DAY)
    var defaultFormat by option("format", DownloadFormat.entries.find { it.name == values["format"] } ?: DownloadFormat.JPG)
    var autoConnect by option("auto_connect", values.flag("auto_connect", true), onAutoConnect)
    var prefetchJpeg by option("prefetch_jpeg", values.flag("prefetch_jpeg", true))
    var keepAwake by option("keep_awake", values.flag("keep_awake", true))
    var showTimeline by option("timeline", values.flag("timeline", true))
    var vibrate by option("vibrate", values.flag("vibrate", true))
    var reduceMotion by option("reduce_motion", values.flag("reduce_motion", false))

    private fun Map<String, *>.flag(key: String, fallback: Boolean) =
        (get(key) as? String)?.toBooleanStrictOrNull() ?: fallback

    private fun <T> option(key: String, initial: T, changed: ((T) -> Unit)? = null) =
        object : ReadWriteProperty<Any?, T> {
            private val current = mutableStateOf(initial)
            override fun getValue(thisRef: Any?, property: KProperty<*>) = current.value
            override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
                if (current.value == value) return
                current.value = value
                write(key, if (value is Enum<*>) value.name else value.toString())
                changed?.invoke(value)
            }
        }
}
