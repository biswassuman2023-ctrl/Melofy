package com.opentune.app.ui.light

/** Keeps the [limit] most recently used items. Safe to use from any thread. */
internal class RecentItems<K, V>(private val limit: Int) {
    private val items = LinkedHashMap<K, V>(limit, 0.75f, true)

    @Synchronized
    operator fun get(key: K): V? = items[key]

    @Synchronized
    operator fun set(key: K, value: V) {
        items[key] = value
        while (items.size > limit) items.remove(items.keys.first())
    }
}
