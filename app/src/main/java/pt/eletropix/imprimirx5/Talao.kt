package pt.eletropix.imprimirx5

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import kotlin.math.sqrt

/** Converte o que foi partilhado (PDF, imagens ou texto) numa imagem a preto e branco com a largura da X5. */
object Talao {
    class Resultado(val pontos: BooleanArray, val altura: Int, val previsao: Bitmap)

    /** Páginas já carregadas (guardadas reduzidas, para se poder voltar a preparar com outras opções). */
    class Documento(val paginas: List<Bitmap>, val cortarLados: Boolean)

    /** escuro: −3 (mais claro) … +3 (mais escuro). paginas: índices a imprimir (null = todas). */
    class Opcoes(val escuro: Int = 0, val rodar: Boolean = false, val paginas: Set<Int>? = null)

    const val MAX_PAGINAS = 10
    private const val MARGEM = 4                       // px de cada lado (0,5 mm)
    private const val LARGURA_UTIL = X5.LARGURA - 2 * MARGEM
    private const val LARGURA_TRABALHO = 800           // as páginas guardam-se com esta largura máxima
    private const val ALTURA_MAX = 8000                // 1 metro de papel

    fun limiar(escuro: Int) = 165 + 20 * escuro.coerceIn(-3, 3)

    // ---------- Carregar ----------

    fun carregar(ctx: Context, uris: List<Uri>, mime: String?): Documento {
        val paginas = mutableListOf<Bitmap>()
        for (uri in uris) {
            if (paginas.size >= MAX_PAGINAS) break
            val dado = mime?.takeIf { uris.size == 1 && !it.endsWith("/*") }
            val tipo = dado ?: ctx.contentResolver.getType(uri) ?: ""
            val pdf = tipo == "application/pdf" || uri.toString().endsWith(".pdf", ignoreCase = true)
            if (pdf) paginas += paginasPdf(ctx, uri, MAX_PAGINAS - paginas.size)
            else paginas += reduzir(imagem(ctx, uri))
        }
        if (paginas.isEmpty()) throw Exception("Não recebi nenhum ficheiro.")
        return Documento(paginas, cortarLados = true)
    }

    /** Texto partilhado (nota, morada, mensagem…): ocupa a largura do papel, sem ser ampliado. */
    fun deTexto(t: String): Documento {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 26f }
        val l = StaticLayout.Builder.obtain(t, 0, t.length, p, LARGURA_UTIL)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).build()
        val b = Bitmap.createBitmap(LARGURA_UTIL, l.height.coerceIn(1, ALTURA_MAX), Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.WHITE)
        l.draw(Canvas(b))
        return Documento(listOf(b), cortarLados = false)
    }

    private fun paginasPdf(ctx: Context, uri: Uri, max: Int): List<Bitmap> {
        // O PdfRenderer precisa de um ficheiro "pesquisável": copia-se primeiro para a cache
        val f = File(ctx.cacheDir, "partilha.pdf")
        (ctx.contentResolver.openInputStream(uri) ?: throw Exception("Não consegui abrir o ficheiro partilhado."))
            .use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        val pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        val r = PdfRenderer(pfd)
        try {
            return (0 until minOf(r.pageCount, max)).map { n ->
                val p = r.openPage(n)
                try {
                    // ~1600 px de largura, mas sem passar de ~12 milhões de píxeis (talões compridos)
                    val escala = minOf(1600f / p.width, sqrt(12_000_000f / (p.width.toFloat() * p.height)))
                    val bmp = Bitmap.createBitmap(
                        (p.width * escala).toInt().coerceAtLeast(1),
                        (p.height * escala).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    )
                    bmp.eraseColor(Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    reduzir(bmp)
                } finally {
                    p.close()
                }
            }
        } finally {
            r.close()
            pfd.close()
        }
    }

    private fun imagem(ctx: Context, uri: Uri): Bitmap {
        val op = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, op) }
        var amostra = 1
        while (op.outWidth / (amostra * 2) >= 1200 && op.outHeight / (amostra * 2) >= 1200) amostra *= 2
        val op2 = BitmapFactory.Options().apply { inSampleSize = amostra; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, op2) }
            ?: throw Exception("Não consegui ler a imagem partilhada.")
        // Fundo transparente → branco
        val branco = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        branco.eraseColor(Color.WHITE)
        Canvas(branco).drawBitmap(bmp, 0f, 0f, null)
        return branco
    }

    /** Guarda as páginas com no máximo LARGURA_TRABALHO de largura (poupa memória; chega para 384 px). */
    private fun reduzir(b: Bitmap): Bitmap {
        val f = minOf(1f, LARGURA_TRABALHO.toFloat() / b.width)
        if (f >= 1f) return b
        return redimensionar(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1))
    }

    // ---------- Preparar ----------

    private fun lum(c: Int) = (299 * Color.red(c) + 587 * Color.green(c) + 114 * Color.blue(c)) / 1000

    /** Caixa com o conteúdo (tudo o que não é quase branco), ou null se a página estiver em branco. */
    private fun caixa(b: Bitmap, limiar: Int): Rect? {
        val w = b.width
        val linha = IntArray(w)
        var l = w; var t = -1; var r = -1; var bo = -1
        for (y in 0 until b.height) {
            b.getPixels(linha, 0, w, 0, y, w, 1)
            var tem = false
            for (x in 0 until w) {
                if (lum(linha[x]) < limiar) {
                    tem = true
                    if (x < l) l = x
                    if (x > r) r = x
                }
            }
            if (tem) { if (t < 0) t = y; bo = y }
        }
        return if (t < 0) null else Rect(l, t, r + 1, bo + 1)
    }

    /** Reduz em passos de metade (melhor qualidade do que de uma vez) até ao tamanho pedido. */
    private fun redimensionar(src: Bitmap, w: Int, h: Int): Bitmap {
        var b = src
        while (b.width / 2 >= w && b.height / 2 >= h) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
        return Bitmap.createScaledBitmap(b, w, h, true)
    }

    private fun rodar90(b: Bitmap): Bitmap = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true)

    fun preparar(doc: Documento, op: Opcoes = Opcoes()): Resultado {
        val escolhidas = doc.paginas.filterIndexed { i, _ -> op.paginas?.contains(i) ?: true }
        if (escolhidas.isEmpty()) throw Exception("Escolha pelo menos uma página.")
        val paginas = if (op.rodar) escolhidas.map { rodar90(it) } else escolhidas
        val lim = limiar(op.escuro)

        // 1. Recorta as margens brancas. Páginas da mesma largura (ex.: PDF) usam o mesmo corte lateral,
        //    para ficarem todas à mesma escala.
        val caixas = paginas.map { p ->
            caixa(p, maxOf(215, lim + 20).coerceAtMost(250))?.let { c ->
                if (doc.cortarLados) c else Rect(0, c.top, p.width, c.bottom)
            }
        }
        val validas = caixas.filterNotNull()
        if (validas.isEmpty()) throw Exception("O ficheiro está em branco.")
        val mesmaLargura = paginas.all { it.width == paginas[0].width }
        val esqComum = validas.minOf { it.left }
        val dirComum = validas.maxOf { it.right }

        // 2. Ajusta cada página à largura útil e empilha-as
        val partes = paginas.indices.mapNotNull { i ->
            val c = caixas[i] ?: return@mapNotNull null
            val esq = if (mesmaLargura) esqComum else c.left
            val largura = ((if (mesmaLargura) dirComum else c.right) - esq).coerceAtLeast(1)
            val recorte = Bitmap.createBitmap(paginas[i], esq, c.top, largura, c.height())
            val escala = LARGURA_UTIL.toFloat() / largura
            val alvoH = (c.height() * escala).toInt().coerceIn(1, ALTURA_MAX)
            if (largura == LARGURA_UTIL) recorte else redimensionar(recorte, LARGURA_UTIL, alvoH)
        }
        val espaco = 16
        val altura = (partes.sumOf { it.height } + espaco * (partes.size - 1)).coerceAtMost(ALTURA_MAX)
        val tudo = Bitmap.createBitmap(X5.LARGURA, altura, Bitmap.Config.ARGB_8888)
        tudo.eraseColor(Color.WHITE)
        val cv = Canvas(tudo)
        var y = 0
        for (p in partes) {
            if (y >= altura) break
            cv.drawBitmap(p, MARGEM.toFloat(), y.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
            y += p.height + espaco
        }
        return paraPontos(tudo, lim)
    }

    /** Limiar para preto e branco (texto e QR code nítidos). Devolve também a pré-visualização. */
    fun paraPontos(b: Bitmap, limiar: Int = limiar(0)): Resultado {
        val w = X5.LARGURA
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val pontos = BooleanArray(w * h)
        for (i in px.indices) {
            val preto = lum(px[i]) < limiar
            pontos[i] = preto
            px[i] = if (preto) Color.BLACK else Color.WHITE
        }
        val prev = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        return Resultado(pontos, h, prev)
    }

    /** Talão de teste (para afinar a densidade). */
    fun teste(densidade: Int): Resultado {
        val b = Bitmap.createBitmap(X5.LARGURA, 260, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.WHITE)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        p.textSize = 34f; p.isFakeBoldText = true
        cv.drawText("Imprimir X5 · teste", 8f, 44f, p)
        p.isFakeBoldText = false; p.textSize = 22f
        cv.drawText("Densidade: $densidade (1 a 7)", 8f, 84f, p)
        cv.drawText("Acentos: ção ã é à õ ü · €", 8f, 114f, p)
        p.textSize = 16f
        cv.drawText("Texto pequeno 0123456789 ABCDEFGHIJ abcdefghij", 8f, 140f, p)
        for (i in 0 until 12) cv.drawRect(8f + i * 30, 160f, 8f + i * 30 + 15, 175f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f
        cv.drawRect(2f, 2f, X5.LARGURA - 2f, 255f, p)
        p.style = Paint.Style.FILL; p.textSize = 20f
        cv.drawText("Se sair claro, aumente; se borrar, diminua.", 8f, 220f, p)
        return paraPontos(b)
    }
}
