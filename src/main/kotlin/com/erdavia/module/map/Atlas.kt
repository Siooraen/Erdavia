package com.erdavia.module.map

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import org.bukkit.Material
import org.bukkit.World
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.math.roundToInt
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Only capture() touches Bukkit. Unknown pixels stay at palette index 0. */
internal data class Scan(val x: Int, val z: Int, val radius: Int, val pixels: ByteArray) {
    companion object {
        private val palette by lazy {
            Material.entries.associateWith { m ->
                val n = m.name
                when {
                    n == "AIR" || n.endsWith("_AIR") -> 0
                    n in listOf("WATER","SEAGRASS","KELP","BUBBLE_COLUMN","KELP_PLANT") -> 1
                    n.endsWith("LEAVES") || n.contains("MOSS") || n.endsWith("LOG") -> 2
                    n.contains("GRASS") || n.contains("FARMLAND") -> 3
                    n.contains("SAND") || n.contains("END_STONE") -> 4
                    n.contains("SNOW") || n.contains("ICE") || n.contains("QUARTZ") -> 5
                    n.contains("STONE") || n.contains("GRAVEL") || n.contains("SLATE") -> 6
                    else -> 7
                }.toByte()
            }
        }
        fun capture(world: World, x: Int, z: Int, r: Int): Scan {
            val pixels = ByteArray((2*r+1)*(2*r+1))
            for (dz in -r..r) for (dx in -r..r) {
                if (dx*dx + dz*dz > r*r) continue
                val bx = x + dx
                val bz = z + dz
                if (!world.isChunkLoaded(bx shr 4, bz shr 4)) continue
                val y = world.getHighestBlockYAt(bx, bz, org.bukkit.HeightMap.WORLD_SURFACE)
                if (y < world.minHeight) continue
                pixels[(dz+r)*(2*r+1)+dx+r] = palette.getValue(world.getBlockAt(bx, y, bz).type)
            }
            return Scan(x,z,r,pixels)
        }
    }
}

/** Offsets are in world blocks. Zoom changes preserve the point being inspected. */
internal data class MapCamera(val large: Boolean, val zoom: Int, val east: Int, val south: Int)

/** Single worker owns every tile. Signed shifts and masks also work west/north of zero. */
internal class Atlas(private val root: Path) {
    private class Tile(val path: Path) {
        val data = if (Files.exists(path)) GZIPInputStream(Files.newInputStream(path)).use {
            it.readNBytes(16385).also { bytes -> require(bytes.size == 16384) { "Invalid tile $path" } }
        } else ByteArray(16384)
        var dirty = false
        fun save() {
            if (!dirty) return
            Files.createDirectories(path.parent)
            val tmp = path.resolveSibling(path.fileName.toString() + ".tmp")
            GZIPOutputStream(Files.newOutputStream(tmp)).use { it.write(data) }
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING)
            }
            dirty = false
        }
    }
    private val tiles = LinkedHashMap<Path,Tile>(128,0.75f,true)
    private val font = Key.key("erdavia:map")
    private val spacing = Key.key("erdavia:offset")
    private fun shift(distance: Int): Component = Component.text(buildString {
        val base = if (distance < 0) 0xF200 else 0xF210
        for (bit in 0..8) if (kotlin.math.abs(distance) and (1 shl bit) != 0) append((base + bit).toChar())
    }).font(spacing)
    fun flush() {
        var first: Exception? = null
        for (tile in tiles.values) {
            try { tile.save() } catch (e: Exception) {
                if (first == null) first = e else first.addSuppressed(e)
            }
        }
        first?.let { throw it }
    }

    fun draw(player: UUID, world: UUID, scan: Scan, camera: MapCamera, yaw: Int, marker: Int): Component {
        val dir = root.resolve(player.toString()).resolve(world.toString())
        val local = HashMap<Long,Tile>()
        fun tile(x: Int, z: Int): Tile {
            val a = x shr 7
            val b = z shr 7
            return local.getOrPut((a.toLong() shl 32) xor (b.toLong() and 0xffffffffL)) {
                val path = dir.resolve("${a}_$b.gz")
                tiles.getOrPut(path) { Tile(path) }
            }
        }
        fun index(x: Int, z: Int) = (z and 127)*128 + (x and 127)
        val r = scan.radius
        scan.pixels.forEachIndexed { i, v ->
            if (v.toInt() != 0) {
                val x = scan.x - r + i % (2*r+1)
                val z = scan.z - r + i / (2*r+1)
                val t = tile(x,z)
                val idx = index(x,z)
                if (t.data[idx] != v) {
                    t.data[idx] = v
                    t.dirty = true
                }
            }
        }
        val large = camera.large
        val width = if (large) 192 else 64
        val height = if (large) 108 else 64
        val step = if (large) camera.zoom else 1
        fun pixel(u: Int, v: Int): Int {
            val x = scan.x + camera.east + (u-width/2)*step
            val z = scan.z + camera.south + (v-height/2)*step
            return tile(x,z).data[index(x,z)].toInt() and 7
        }
        val out = Component.text().font(font).shadowColor(ShadowColor.none())
        // Each strip occupies 32 * 7 units, centred on the ActionBar origin.
        for (row in 0 until height/2) for (part in 0 until width/64) {
            val strip = buildString {
                append('\uF100')
                for (i in 0..31) {
                    val u = part*64 + i*2
                    val v = row*2
                    val mask = pixel(u,v) + (pixel(u+1,v) shl 3) +
                        (pixel(u,v+1) shl 6) + (pixel(u+1,v+1) shl 9)
                    append((0xE000 + mask).toChar())
                }
                append('\uF100')
            }
            val flags = row + if (large) 128 else 0
            out.append(Component.text(strip, TextColor.color(0xFC0000 + (flags shl 8) + part)))
        }
        if (large) {
            // 16:9 frame advances 17 pixels; the companion space resets the pen.
            out.append(Component.text("\uF104\uF105", TextColor.color(0xFBFF00)))
            out.append(Component.text("\uF104\uF105", TextColor.color(0xFB8000)))
            val x = (-camera.east.toDouble()/step).roundToInt()
            val z = (-camera.south.toDouble()/step).roundToInt()
            if (x in -96..96 && z in -54..54) {
                // X travels in the pen position, the other fields in RGB (F8..FA).
                val packed = ((marker - 4) * 109 + z + 54) * 64 + (((yaw + 2) / 4) and 63)
                out.append(shift(x * 2))
                out.append(Component.text("\uF102\uF103", TextColor.color(0xF80000 + packed)))
                out.append(shift(-x * 2))
            }
        } else {
            out.append(Component.text("\uF101\uF103", TextColor.color(0xFB0000)))
            out.append(Component.text("\uF102\uF103", TextColor.color(0xFB0000 + (marker shl 8) + yaw)))
        }
        while (tiles.size > 512) {
            val it = tiles.values.iterator()
            it.next().save()
            it.remove()
        }
        return out.build()
    }
}
