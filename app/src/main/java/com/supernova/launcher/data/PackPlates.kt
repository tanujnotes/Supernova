package com.supernova.launcher.data

import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get

// What a pack puts on the apps it has no icon for, read from its appfilter
// as the reference launcher reads it (#430): every image an iconback,
// iconmask or iconupon names, whatever its attribute is called, and the
// scale the app's icon is drawn at among them. Each app gets one of each
// list, picked from its component.
class PackPlates(
    private val backs: List<Drawable>,
    private val masks: List<Drawable>,
    private val upons: List<Drawable>,
    private val scale: Float
) {

    // A mask is cut out of the icon; one drawn as a shape (clear at its
    // corner, solid in its middle) is kept instead, the icon cut to it.
    private val maskKeeps = masks.firstOrNull()?.let(::drawnAsShape) == true

    val drawables: List<Drawable> get() = backs + masks + upons

    // Null for a pack with none of them: its apps keep their own icons.
    fun forComponent(component: String?): IconPackDecoration? {
        if (backs.isEmpty() && masks.isEmpty() && upons.isEmpty()) return null
        return IconPackDecoration(
            back = pick(backs, component),
            mask = pick(masks, component),
            upon = pick(upons, component),
            scale = scale,
            maskKeeps = maskKeeps
        )
    }

    // The backs' typical width, for a pack with no art of its own to size
    // its plated icons by.
    fun backsBox(): Float? = PackArtBox.of(backs)

    // component is null where there is nothing to key on, which takes the
    // first, the way this always behaved.
    private fun pick(list: List<Drawable>, component: String?): Drawable? = when {
        list.isEmpty() -> null
        component == null -> list.first()
        else -> list[IconPackRepository.backIndex(component, list.size)]
    }

    private fun drawnAsShape(mask: Drawable): Boolean {
        val bitmap = createBitmap(PROBE_SIZE, PROBE_SIZE)
        mask.setBounds(0, 0, PROBE_SIZE, PROBE_SIZE)
        mask.draw(android.graphics.Canvas(bitmap))
        val corner = Color.alpha(bitmap[0, 0])
        val middle = Color.alpha(bitmap[PROBE_SIZE / 2, PROBE_SIZE / 2])
        bitmap.recycle()
        return keepsInside(corner, middle)
    }

    companion object {
        // The scale an app's icon is drawn at when the pack names none.
        const val DEFAULT_SCALE = 0.75f

        private const val PROBE_SIZE = 64
        private const val SOLID = 128

        fun keepsInside(cornerAlpha: Int, middleAlpha: Int): Boolean = cornerAlpha == 0 && middleAlpha >= SOLID

        // The images an iconback, iconmask or iconupon names: every
        // attribute's value, in the file's order. Packs mostly write img1,
        // img2..., but some start at img0 or skip one (#430: a back as img2,
        // an upon as img0).
        fun images(attributes: List<Pair<String, String>>): List<String> =
            attributes.map { it.second.trim() }.filter { it.isNotEmpty() }

        // A <scale factor>, else the default; a factor that isn't a number
        // leaves it as it was.
        fun scaleOf(factor: String?, current: Float): Float =
            factor?.trim()?.toFloatOrNull()?.takeIf { it > 0f } ?: current

        val EMPTY = PackPlates(emptyList(), emptyList(), emptyList(), DEFAULT_SCALE)
    }
}
