package pt.eletropix.imprimirx5

import java.io.ByteArrayOutputStream

/**
 * Protocolo da impressora térmica X5 (família "cat printer"), obtido da app Tiny Print 1.3.87
 * (com.lib.blueUtils.BluetoothOrder / PrintDataUtils) — o mesmo que já funciona na página de reparações.
 *
 * pacote = 51 78 CMD 00 LEN_lo LEN_hi DADOS… CRC8(DADOS) FF   (CRC-8, polinómio 0x07)
 */
object X5 {
    const val LARGURA = 384 // píxeis por linha (48 mm)
    const val PX_POR_MM = 8

    private val TABELA = IntArray(256).also { t ->
        for (i in 0 until 256) {
            var c = i
            repeat(8) { c = if ((c and 0x80) != 0) ((c shl 1) xor 0x07) and 0xff else (c shl 1) and 0xff }
            t[i] = c
        }
    }

    fun crc8(d: ByteArray): Int {
        var c = 0
        for (b in d) c = TABELA[(c xor (b.toInt() and 0xff)) and 0xff]
        return c
    }

    fun pacote(cmd: Int, dados: ByteArray): ByteArray {
        val n = dados.size
        val p = ByteArray(n + 8)
        p[0] = 0x51; p[1] = 0x78; p[2] = cmd.toByte(); p[3] = 0
        p[4] = (n and 0xff).toByte(); p[5] = ((n shr 8) and 0xff).toByte()
        System.arraycopy(dados, 0, p, 6, n)
        p[n + 6] = crc8(dados).toByte()
        p[n + 7] = 0xff.toByte()
        return p
    }

    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun u16(v: Int) = b(v and 0xff, (v shr 8) and 0xff)

    /** Pede o estado (papel, tampa, temperatura, bateria). */
    val PEDIR_ESTADO: ByteArray get() = pacote(0xa3, b(0))

    /**
     * Converte uma imagem 1-bit (`pontos[y*LARGURA+x]` = true para preto) nos bytes a enviar.
     * @param densidade 1 (clara) a 7 (escura); 4 = normal, como na app.
     */
    fun comandos(pontos: BooleanArray, altura: Int, densidade: Int, avancoMm: Int): ByteArray {
        val dens = densidade.coerceIn(1, 7)
        val energia = Math.round(13000 * (1 + (dens - 4) * 0.15)).toInt()
        val out = ByteArrayOutputStream(altura * 56 + 200)
        out.write(pacote(0xa4, b(0x33)))                                                    // qualidade
        out.write(pacote(0xa6, b(0xaa, 0x55, 0x17, 0x38, 0x44, 0x5f, 0x5f, 0x5f, 0x44, 0x38, 0x2c))) // início
        out.write(pacote(0xaf, u16(energia)))                                               // energia
        out.write(pacote(0xbe, b(1)))                                                       // modo texto (P/B)
        out.write(pacote(0xbd, b(10)))                                                      // velocidade
        val bpl = LARGURA / 8
        for (y in 0 until altura) {
            val linha = ByteArray(bpl)
            val base = y * LARGURA
            for (x in 0 until LARGURA) {
                // píxel da esquerda = bit 0
                if (pontos[base + x]) linha[x shr 3] = (linha[x shr 3].toInt() or (1 shl (x and 7))).toByte()
            }
            out.write(pacote(0xa2, linha))
        }
        out.write(pacote(0xbd, b(25)))
        out.write(pacote(0xa1, u16(avancoMm.coerceIn(0, 60) * PX_POR_MM)))                  // avançar papel
        out.write(pacote(0xa6, b(0xaa, 0x55, 0x17, 0, 0, 0, 0, 0, 0, 0, 0x17)))            // fim
        out.write(PEDIR_ESTADO)
        return out.toByteArray()
    }
}
