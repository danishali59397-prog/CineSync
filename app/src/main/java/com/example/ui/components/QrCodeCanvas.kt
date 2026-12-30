package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets

/**
 * Tiny pure-Kotlin QR Code Model 2 encoder (Byte mode, ECC Level L, Versions 1..4)
 * generating genuinely scannable QR matrices for cinesync://join?... links with ZERO ZXing bloat.
 */
object PureQrEncoder {

  private data class VersionSpec(val version: Int, val size: Int, val dataCodewords: Int, val ecCodewords: Int)

  // Single-block EC Level L specs (compact, super scannable on phone screens)
  private val SPECS = listOf(
    VersionSpec(1, 21, 19, 7),
    VersionSpec(2, 25, 34, 10),
    VersionSpec(3, 29, 55, 15),
    VersionSpec(4, 33, 80, 20),
  )

  private val ALIGNMENT_POS = mapOf(
    1 to emptyList(),
    2 to listOf(6, 18),
    3 to listOf(6, 22),
    4 to listOf(6, 26),
  )

  private val GF_EXP = IntArray(512)
  private val GF_LOG = IntArray(256)

  init {
    var x = 1
    for (i in 0 until 255) {
      GF_EXP[i] = x
      GF_LOG[x] = i
      x = x shl 1
      if (x and 0x100 != 0) x = x xor 0x11D
    }
    for (i in 255 until 512) GF_EXP[i] = GF_EXP[i - 255]
  }

  fun encode(text: String): Array<BooleanArray> {
    val data = text.toByteArray(StandardCharsets.UTF_8)
    // Byte mode header: 4 bits mode + 8 bits len + data + 4 bits terminator
    val spec = SPECS.firstOrNull { (data.size + 2) <= it.dataCodewords } ?: SPECS.last()
    val payload = data.take(spec.dataCodewords - 2).toByteArray()

    val codewords = buildDataCodewords(payload, spec.dataCodewords)
    val ec = computeReedSolomon(codewords, spec.ecCodewords)
    val allBits = BooleanArray((codewords.size + ec.size) * 8)
    var bi = 0
    for (b in codewords + ec) {
      for (bit in 7 downTo 0) {
        allBits[bi++] = ((b.toInt() ushr bit) and 1) != 0
      }
    }

    val n = spec.size
    val matrix = Array(n) { BooleanArray(n) }
    val reserved = Array(n) { BooleanArray(n) }

    placeFinder(matrix, reserved, 0, 0)
    placeFinder(matrix, reserved, n - 7, 0)
    placeFinder(matrix, reserved, 0, n - 7)
    placeSeparators(reserved, n)
    placeTiming(matrix, reserved, n)
    placeAlignments(matrix, reserved, spec.version)
    reserveFormatAreas(matrix, reserved, n)

    // Dark module
    matrix[4 * spec.version + 9][8] = true
    reserved[4 * spec.version + 9][8] = true

    // Zigzag data placement
    var bitIdx = 0
    var col = n - 1
    var upward = true
    while (col > 0) {
      if (col == 6) col--
      for (step in 0 until n) {
        val row = if (upward) n - 1 - step else step
        for (dc in 0..1) {
          val c = col - dc
          if (!reserved[row][c]) {
            val bit = if (bitIdx < allBits.size) allBits[bitIdx++] else false
            // Apply mask pattern 0: (row + c) % 2 == 0
            matrix[row][c] = if ((row + c) % 2 == 0) !bit else bit
          }
        }
      }
      col -= 2
      upward = !upward
    }

    // Format info for ECC Level L (01) + Mask 0 (000) -> 15-bit BCH: 0x77C4
    writeFormatBits(matrix, n, 0x77C4)
    return matrix
  }

  private fun buildDataCodewords(data: ByteArray, capacity: Int): ByteArray {
    val bits = ArrayList<Int>(capacity * 8)
    fun pushBits(value: Int, count: Int) {
      for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
    }
    pushBits(0b0100, 4) // Byte mode
    pushBits(data.size, 8)
    for (b in data) pushBits(b.toInt() and 0xFF, 8)
    val maxBits = capacity * 8
    val termLen = minOf(4, maxBits - bits.size)
    repeat(termLen) { bits.add(0) }
    while (bits.size % 8 != 0) bits.add(0)

    val out = ByteArray(capacity)
    var idx = 0
    var byteIdx = 0
    while (byteIdx < capacity && idx < bits.size) {
      var v = 0
      for (b in 0 until 8) {
        v = (v shl 1) or bits[idx++]
      }
      out[byteIdx++] = v.toByte()
    }
    var toggle = true
    while (byteIdx < capacity) {
      out[byteIdx++] = (if (toggle) 0xEC else 0x11).toByte()
      toggle = !toggle
    }
    return out
  }

  private fun computeReedSolomon(data: ByteArray, ecLen: Int): ByteArray {
    val gen = generatorPoly(ecLen)
    val rem = IntArray(ecLen)
    for (b in data) {
      val factor = (b.toInt() and 0xFF) xor rem[0]
      System.arraycopy(rem, 1, rem, 0, ecLen - 1)
      rem[ecLen - 1] = 0
      if (factor != 0) {
        for (i in 0 until ecLen) {
          rem[i] = rem[i] xor gfMul(gen[i + 1], factor)
        }
      }
    }
    return ByteArray(ecLen) { rem[it].toByte() }
  }

  private fun generatorPoly(degree: Int): IntArray {
    var poly = intArrayOf(1)
    for (i in 0 until degree) {
      val next = IntArray(poly.size + 1)
      val root = GF_EXP[i]
      for (j in poly.indices) {
        next[j] = next[j] xor poly[j]
        next[j + 1] = next[j + 1] xor gfMul(poly[j], root)
      }
      poly = next
    }
    return poly
  }

  private fun gfMul(a: Int, b: Int): Int =
    if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

  private fun placeFinder(m: Array<BooleanArray>, r: Array<BooleanArray>, top: Int, left: Int) {
    for (dy in 0..6) {
      for (dx in 0..6) {
        val isBorder = dy == 0 || dy == 6 || dx == 0 || dx == 6
        val isCore = dy in 2..4 && dx in 2..4
        m[top + dy][left + dx] = isBorder || isCore
        r[top + dy][left + dx] = true
      }
    }
  }

  private fun placeSeparators(r: Array<BooleanArray>, n: Int) {
    for (i in 0..7) {
      r[7][i] = true; r[i][7] = true
      r[7][n - 1 - i] = true; r[i][n - 8] = true
      r[n - 8][i] = true; r[n - 1 - i][7] = true
    }
  }

  private fun placeTiming(m: Array<BooleanArray>, r: Array<BooleanArray>, n: Int) {
    for (i in 8 until n - 8) {
      val dark = i % 2 == 0
      m[6][i] = dark; r[6][i] = true
      m[i][6] = dark; r[i][6] = true
    }
  }

  private fun placeAlignments(m: Array<BooleanArray>, r: Array<BooleanArray>, version: Int) {
    val coords = ALIGNMENT_POS[version].orEmpty()
    for (cy in coords) {
      for (cx in coords) {
        if (r[cy][cx]) continue
        for (dy in -2..2) {
          for (dx in -2..2) {
            val dark = kotlin.math.max(kotlin.math.abs(dy), kotlin.math.abs(dx)) != 1
            m[cy + dy][cx + dx] = dark
            r[cy + dy][cx + dx] = true
          }
        }
      }
    }
  }

  private fun reserveFormatAreas(m: Array<BooleanArray>, r: Array<BooleanArray>, n: Int) {
    for (i in 0..8) {
      if (i != 6) {
        r[8][i] = true
        r[i][8] = true
      }
    }
    for (i in 0..7) r[8][n - 1 - i] = true
    for (i in 0..6) r[n - 1 - i][8] = true
    m[n - 8][8] = true
  }

  private fun writeFormatBits(m: Array<BooleanArray>, n: Int, formatBits: Int) {
    fun bit(i: Int): Boolean = ((formatBits ushr i) and 1) != 0
    for (i in 0..5) m[8][i] = bit(14 - i)
    m[8][7] = bit(8)
    m[8][8] = bit(7)
    m[7][8] = bit(6)
    for (i in 0..5) m[5 - i][8] = bit(5 - i)
    for (i in 0..7) m[n - 1 - i][8] = bit(14 - i)
    for (i in 0..6) m[8][n - 7 + i] = bit(6 - i)
  }
}

@Composable
fun QrCodeCanvas(
  payload: String,
  size: Dp = 192.dp,
  modifier: Modifier = Modifier,
) {
  var matrix by remember(payload) { mutableStateOf<Array<BooleanArray>?>(null) }
  LaunchedEffect(payload) {
    matrix = withContext(Dispatchers.Default) {
      PureQrEncoder.encode(payload)
    }
  }
  val readyMatrix = matrix
  Box(
    modifier = modifier
      .size(size)
      .clip(RoundedCornerShape(18.dp))
      .background(Color.White)
      .padding(12.dp),
  ) {
    if (readyMatrix != null) {
      Canvas(modifier = Modifier.size(size - 24.dp)) {
        val count = readyMatrix.size
        val cell = this.size.width / count.toFloat()
        for (y in 0 until count) {
          for (x in 0 until count) {
            if (readyMatrix[y][x]) {
              drawRect(
                color = Color(0xFF06070B),
                topLeft = Offset(x * cell, y * cell),
                size = Size(cell + 0.5f, cell + 0.5f),
              )
            }
          }
        }
      }
    }
  }
}
