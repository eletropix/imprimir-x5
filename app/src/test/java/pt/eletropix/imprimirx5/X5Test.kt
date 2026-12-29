package pt.eletropix.imprimirx5

import org.junit.Assert.assertEquals
import org.junit.Test

/** Os pacotes têm de ser iguais aos da app Tiny Print e aos da versão web (já testada na X5). */
class X5Test {
    private fun hex(a: ByteArray) = a.joinToString(" ") { "%02x".format(it.toInt() and 0xff) }

    private fun pacotes(b: ByteArray): List<String> {
        val r = mutableListOf<String>()
        var o = 0
        while (o < b.size) {
            val n = (b[o + 4].toInt() and 0xff) or ((b[o + 5].toInt() and 0xff) shl 8)
            r += hex(b.copyOfRange(o, o + n + 8))
            o += n + 8
        }
        return r
    }

    @Test fun crcIgualAoApk() {
        assertEquals(0x99, X5.crc8(byteArrayOf(0x33)))
        assertEquals(0xf9, X5.crc8(byteArrayOf(48, 0)))
    }

    @Test fun sequenciaIgualAWeb() {
        val p = BooleanArray(X5.LARGURA * 2)
        p[0] = true; p[7] = true; p[8] = true // linha 0: píxeis 0, 7 e 8
        p[X5.LARGURA + 383] = true            // linha 1: último píxel
        val k = pacotes(X5.comandos(p, 2, 4, 12))
        assertEquals("51 78 a4 00 01 00 33 99 ff", k[0])
        assertEquals("51 78 a6 00 0b 00 aa 55 17 38 44 5f 5f 5f 44 38 2c a1 ff", k[1])
        assertEquals("51 78 af 00 02 00 c8 32 db ff", k[2])
        assertEquals("51 78 be 00 01 00 01 07 ff", k[3])
        assertEquals("51 78 bd 00 01 00 0a 36 ff", k[4])
        assert(k[5].startsWith("51 78 a2 00 30 00 81 01 00"))
        assert(k[6].endsWith("00 80 89 ff"))
        assertEquals("51 78 bd 00 01 00 19 4f ff", k[7])
        assertEquals("51 78 a1 00 02 00 60 00 f5 ff", k[8])
        assertEquals("51 78 a6 00 0b 00 aa 55 17 00 00 00 00 00 00 00 17 11 ff", k[9])
        assertEquals("51 78 a3 00 01 00 00 00 ff", k[10])
        assertEquals(11, k.size)
    }
}
