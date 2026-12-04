package io.github.wingedpanther.cleanmytv.home

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Real photos built into Home (assets/nasa): space pictures from NASA's Image and Video Library, cropped to
 * 1920x1080 (Home draws at 1080p). NASA's own pictures are public domain; the ones made with partners or
 * processed by others are free to use with the credit, which the theme carousel shows under each picture.
 * A picture with a non-commercial licence was left out on purpose.
 */
internal object NasaThemes {
    private class Photo(val file: String, val credit: String)
    private class Theme(val id: String, val name: String, val look: JSONObject, val photos: List<Photo>)

    private fun look(accent: String, background: String, viz: String) = JSONObject()
        .put("accent", accent).put("focus", "lift").put("background", background).put("wallpaper_dim", 15)
        .put("viz_style", viz).put("viz_colour", "accent").put("viz_peaks", false)

    private val THEMES = listOf(
        Theme("nasa-nebulae", L("Nebulae · NASA", "Туманности · NASA"), look("#FFA35C", "#0B0B14", "mirror"), listOf(
            Photo("nebulae-0", "NASA, ESA, CSA, STScI (James Webb)"),
            Photo("nebulae-1", "NASA, ESA, M. Livio, Hubble 20th Anniversary Team (STScI)"),
            Photo("nebulae-2", "NASA, ESA, Hubble Heritage Team (STScI/AURA)"),
            Photo("nebulae-3", "NASA, ESA, M. Livio, Hubble 20th Anniversary Team (STScI)"),
            Photo("nebulae-4", "NASA, ESA, Hubble Heritage Team (STScI/AURA)"),
            Photo("nebulae-5", "NASA, ESA, J. Hester, A. Loll (Arizona State University)"),
        )),
        Theme("nasa-worlds", L("Planets & galaxies · NASA", "Планеты и галактики · NASA"), look("#8AB4FF", "#05070D", "wave"), listOf(
            Photo("worlds-0", "NASA/JPL-Caltech/Space Science Institute (Cassini)"),
            Photo("worlds-1", "NASA/JPL-Caltech/SwRI/MSSS (Juno); processing Kevin M. Gill, CC BY"),
            Photo("worlds-2", "NASA/NOAA/GSFC/Suomi NPP/VIIRS/Norman Kuring"),
            Photo("worlds-3", "NASA, Hubble Heritage Team (STScI/AURA)"),
            Photo("worlds-4", "ESA/Hubble & NASA"),
        )),
        Theme("nasa-orbit", L("Earth from orbit · NASA", "Земля с орбиты · NASA"), look("#5CF2B0", "#03080C", "wave"), listOf(
            Photo("orbit-0", "NASA, International Space Station"),
            Photo("orbit-1", "NASA, International Space Station"),
            Photo("orbit-2", "NASA, International Space Station"),
            Photo("orbit-3", "NASA, International Space Station"),
        )),
    )

    val IDS: Set<String> = THEMES.map { it.id }.toSet()

    /** Copies the photo themes into the theme set being built, and adds them to [order]. */
    fun install(ctx: Context, order: JSONArray) {
        for (t in THEMES) {
            ThemePack.meta(ctx, JSONObject().put("id", t.id).put("name", t.name).put("look", t.look)
                .put("credits", JSONArray(t.photos.map { it.credit })))
            t.photos.forEachIndexed { i, p ->
                ctx.assets.open("nasa/${p.file}.jpg").use { input -> ThemePack.target(ctx, "${t.id}:$i").outputStream().use { input.copyTo(it) } }
            }
            order.put(t.id)
        }
    }
}
