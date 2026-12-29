package pt.eletropix.imprimirx5

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/**
 * Recebe o que for partilhado («Partilhar → Imprimir na X5»): PDF, imagens ou texto.
 * Mostra a pré-visualização com as opções (cópias, claro/escuro, rodar, páginas) e imprime —
 * logo ao abrir, se «Imprimir logo ao partilhar» estiver ligado.
 */
@SuppressLint("SetTextI18n")
class PartilhaActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var txtEstado: TextView
    private lateinit var barra: ProgressBar
    private lateinit var btnImprimir: Button
    private lateinit var btnEscolher: Button
    private lateinit var imagem: ImageView
    private lateinit var opcoes: LinearLayout
    private lateinit var txtCopias: TextView
    private lateinit var txtEscuro: TextView
    private lateinit var linhaPaginas: LinearLayout
    private lateinit var blocoPaginas: View

    private var doc: Talao.Documento? = null
    private var talao: Talao.Resultado? = null
    private var aEscolher = false
    private var aImprimir = false
    private var geracao = 0

    // Opções deste documento (começam com as predefinições do ecrã principal)
    private var copias = 1
    private var escuro = 0
    private var rodar = false
    private val paginas = sortedSetOf<Int>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val corTexto = Color.rgb(20, 32, 43)

    private fun texto(t: String, tam: Float = 15f, negrito: Boolean = false) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(corTexto)
        if (negrito) typeface = Typeface.DEFAULT_BOLD
    }

    /** Ao voltar do ecrã de escolha da impressora, imprime logo (sem ter de partilhar outra vez). */
    override fun onResume() {
        super.onResume()
        if (aEscolher && prefs.endereco != null) {
            aEscolher = false
            btnEscolher.visibility = View.GONE
            if (prefs.imprimirLogo) imprimir() else estado("Impressora escolhida. Toque em «Imprimir».")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        copias = prefs.copias
        escuro = prefs.escuro

        txtEstado = texto("A preparar…", 16f)
        barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; isIndeterminate = true }
        btnImprimir = Button(this).apply { text = "Imprimir"; isEnabled = false; setOnClickListener { imprimir() } }
        btnEscolher = Button(this).apply {
            text = "Escolher impressora"; visibility = View.GONE
            setOnClickListener {
                aEscolher = true
                startActivity(Intent(this@PartilhaActivity, MainActivity::class.java).putExtra(MainActivity.EXTRA_ESCOLHER, true))
            }
        }
        val btnFechar = Button(this).apply { text = "Fechar"; setOnClickListener { finish() } }
        val botoes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(btnImprimir); addView(btnEscolher); addView(btnFechar)
        }
        val cabecalho = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(4))
            addView(txtEstado); addView(barra); addView(botoes)
        }

        opcoes = criarOpcoes()
        imagem = ImageView(this).apply {
            adjustViewBounds = true
            setBackgroundColor(Color.WHITE)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val previsao = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(220, 224, 228))
            addView(LinearLayout(this@PartilhaActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(16), dp(8), dp(16), dp(24))
                addView(opcoes, LinearLayout.LayoutParams(-1, -2))
                addView(imagem, LinearLayout.LayoutParams(dp(300), -2).apply { topMargin = dp(12) })
            })
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(cabecalho)
            addView(previsao, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(Rodape.criar(this@PartilhaActivity))
        })

        val uris = ficheiros(intent)
        val txt = if (uris.isEmpty()) textoPartilhado(intent) else null
        if (uris.isEmpty() && txt == null) { estado("Não recebi nada para imprimir."); barra.visibility = View.GONE; return }
        Thread {
            try {
                val d = if (txt != null) Talao.deTexto(txt) else Talao.carregar(this, uris, intent.type)
                runOnUiThread {
                    doc = d
                    paginas.clear(); paginas.addAll(d.paginas.indices)
                    montarPaginas(d.paginas.size)
                    recalcular(imprimirDepois = prefs.imprimirLogo)
                }
            } catch (e: Exception) {
                estado(e.message ?: "Não consegui ler o que foi partilhado.")
                runOnUiThread { barra.visibility = View.GONE }
            } catch (e: OutOfMemoryError) {
                estado("O ficheiro é demasiado grande.")
                runOnUiThread { barra.visibility = View.GONE }
            }
        }.start()
    }

    // ---------- Opções ----------

    private fun criarOpcoes(): LinearLayout {
        val painel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        // Cópias
        txtCopias = texto("", 16f, true).apply { gravity = Gravity.CENTER; minWidth = dp(40) }
        fun botaoMais(t: String, d: Int) = Button(this).apply {
            text = t; textSize = 18f
            setOnClickListener { copias = (copias + d).coerceIn(1, 20); mostrarCopias() }
        }
        painel.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(texto("Cópias"), LinearLayout.LayoutParams(0, -2, 1f))
            addView(botaoMais("−", -1), LinearLayout.LayoutParams(dp(52), dp(48)))
            addView(txtCopias)
            addView(botaoMais("+", 1), LinearLayout.LayoutParams(dp(52), dp(48)))
        })
        mostrarCopias()

        // Claro / escuro
        txtEscuro = texto("")
        painel.addView(txtEscuro)
        painel.addView(SeekBar(this).apply {
            max = 6; progress = escuro + 3
            mostrarEscuro()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) { escuro = v - 3; mostrarEscuro() }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) { recalcular() }
            })
        })

        // Rodar
        painel.addView(CheckBox(this).apply {
            text = "Rodar 90° (imprimir ao comprido)"; setTextColor(corTexto); isChecked = rodar
            setOnCheckedChangeListener { _, v -> rodar = v; recalcular() }
        })

        // Páginas (só aparece com mais de uma)
        linhaPaginas = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        blocoPaginas = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(texto("Páginas a imprimir"))
            addView(HorizontalScrollView(this@PartilhaActivity).apply { addView(linhaPaginas) })
        }
        painel.addView(blocoPaginas)
        return painel
    }

    private fun mostrarCopias() { txtCopias.text = copias.toString() }

    private fun mostrarEscuro() {
        val d = when {
            escuro < 0 -> "mais claro"
            escuro > 0 -> "mais escuro"
            else -> "normal"
        }
        txtEscuro.text = "Claro / escuro: ${if (escuro > 0) "+" else ""}$escuro ($d)"
    }

    private fun montarPaginas(n: Int) {
        linhaPaginas.removeAllViews()
        blocoPaginas.visibility = if (n > 1) View.VISIBLE else View.GONE
        for (i in 0 until n) {
            linhaPaginas.addView(CheckBox(this).apply {
                text = "${i + 1}"; setTextColor(corTexto); isChecked = i in paginas
                setOnCheckedChangeListener { _, v -> if (v) paginas.add(i) else paginas.remove(i); recalcular() }
            })
        }
    }

    /** Volta a preparar a imagem com as opções atuais e atualiza a pré-visualização. */
    private fun recalcular(imprimirDepois: Boolean = false) {
        val d = doc ?: return
        val g = ++geracao
        val op = Talao.Opcoes(escuro, rodar, paginas.toSet())
        btnImprimir.isEnabled = false
        if (!aImprimir) { barra.visibility = View.VISIBLE; barra.isIndeterminate = true }
        Thread {
            val r = try { Talao.preparar(d, op) } catch (e: Exception) { e } catch (e: OutOfMemoryError) { Exception("O ficheiro é demasiado grande.") }
            runOnUiThread {
                if (g != geracao) return@runOnUiThread // entretanto mudou outra opção
                if (!aImprimir) barra.visibility = View.GONE
                if (r is Talao.Resultado) {
                    talao = r
                    imagem.setImageBitmap(r.previsao)
                    btnImprimir.isEnabled = !aImprimir
                    if (imprimirDepois) imprimir()
                    else if (!aImprimir) estado("Pronto. Ajuste as opções se quiser e toque em «${btnImprimir.text}».")
                } else {
                    talao = null
                    estado((r as Exception).message ?: "Não consegui preparar a impressão.")
                }
            }
        }.start()
    }

    // ---------- Receber ----------

    private fun ficheiros(i: Intent): List<Uri> = when (i.action) {
        Intent.ACTION_SEND -> listOfNotNull(
            if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") (i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
        )
        Intent.ACTION_SEND_MULTIPLE ->
            (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()
        Intent.ACTION_VIEW -> listOfNotNull(i.data)
        else -> emptyList()
    }

    private fun textoPartilhado(i: Intent): String? {
        if (i.action != Intent.ACTION_SEND) return null
        val t = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
        if (t.isNullOrEmpty()) return null
        val assunto = i.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
        return if (!assunto.isNullOrEmpty() && !t.startsWith(assunto)) "$assunto\n\n$t" else t
    }

    // ---------- Imprimir ----------

    private fun estado(t: String) = runOnUiThread { txtEstado.text = t }

    private fun imprimir() {
        val t = talao ?: return
        val end = prefs.endereco
        if (end == null) {
            estado("Ainda não escolheu a impressora. Toque em «Escolher impressora».")
            barra.visibility = View.GONE
            btnEscolher.visibility = View.VISIBLE
            return
        }
        if (!Permissoes.garantir(this, 1)) return
        if (Impressora.ocupada) { estado("Já está a imprimir outra coisa. Espere um pouco."); return }
        Impressora.ocupada = true
        aImprimir = true
        btnImprimir.isEnabled = false
        barra.visibility = View.VISIBLE
        barra.isIndeterminate = true
        estado("A ligar a ${prefs.nome ?: "impressora"}…")
        val n = copias
        Thread {
            val lig = Impressora.nova(this)
            var ok = false
            try {
                lig.imprimir(end, t.pontos, t.altura, prefs.densidade, prefs.avancoMm, n) { k, f ->
                    runOnUiThread { barra.isIndeterminate = false; barra.progress = (f * 100).toInt() }
                    estado(if (n > 1) "A imprimir cópia $k de $n… ${(f * 100).toInt()}%" else "A imprimir… ${(f * 100).toInt()}%")
                }
                ok = true
                estado(if (n > 1) "Impressas $n cópias. ✔" else "Impresso. ✔")
            } catch (e: Exception) {
                estado(e.message ?: "Erro ao imprimir.")
            } finally {
                lig.fechar()
                Impressora.ocupada = false
                runOnUiThread {
                    aImprimir = false
                    if (ok) btnImprimir.text = "Imprimir de novo"
                    btnImprimir.isEnabled = talao != null
                    barra.visibility = View.GONE
                }
            }
        }.start()
    }

    override fun onRequestPermissionsResult(pedido: Int, permissoes: Array<out String>, resultados: IntArray) {
        if (Permissoes.tem(this)) imprimir()
        else { estado("Sem a permissão de Bluetooth a app não consegue imprimir."); barra.visibility = View.GONE }
    }
}
