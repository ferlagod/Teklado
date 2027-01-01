// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.ime

import com.ferlagod.teklado.R

enum class Tool(val id: String, val icon: Int, /** Recurso de texto. */ val title: Int) {
    CLIPBOARD("clipboard", R.drawable.ic_clipboard, R.string.tool_clipboard),
    TRANSLATE("translate", R.drawable.ic_translate, R.string.tool_translate),
    EDIT("edit", R.drawable.ic_edit, R.string.tool_edit),
    THEME("theme", R.drawable.ic_palette, R.string.tool_theme),
    SETTINGS("settings", R.drawable.ic_settings, R.string.tool_settings),
    HAND("hand", R.drawable.ic_draw, R.string.tool_hand),
    EMOJI("emoji", R.drawable.ic_emoji, R.string.tool_emoji),
    ONE_HAND("onehand", R.drawable.ic_one_hand, R.string.tool_onehand),
    FLOATING("floating", R.drawable.ic_floating, R.string.tool_floating),
    SPLIT("split", R.drawable.ic_split, R.string.tool_split),
    RESIZE("resize", R.drawable.ic_height, R.string.tool_resize),
    INCOGNITO("incognito", R.drawable.ic_incognito, R.string.tool_incognito),
    MORSE("morse", R.drawable.ic_morse, R.string.tool_morse),
    UNDO("undo", R.drawable.ic_undo, R.string.tool_undo),
    REDO("redo", R.drawable.ic_redo, R.string.tool_redo);

    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } }
}
