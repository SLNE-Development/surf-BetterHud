package kr.toxicity.hud.popup

import kr.toxicity.hud.api.popup.PopupUpdater

/** Claim a mapped popup key before attaching its iterator to a group. */
internal object PopupKeyRegistry {
    fun refresh(keys: MutableMap<Any, PopupUpdater>, key: Any): Boolean {
        while (true) {
            val existing = keys[key] ?: return false
            if (existing.update()) return true
            keys.remove(key, existing)
        }
    }

    fun claim(keys: MutableMap<Any, PopupUpdater>, key: Any, candidate: PopupUpdater): Boolean {
        while (true) {
            val existing = keys.putIfAbsent(key, candidate) ?: return true
            if (existing.update()) return false
            keys.remove(key, existing)
        }
    }
}
