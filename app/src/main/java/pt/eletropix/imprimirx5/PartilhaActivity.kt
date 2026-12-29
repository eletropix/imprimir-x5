package pt.eletropix.imprimirx5

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/** Recebe qualquer PDF ou imagem partilhado («Partilhar → Imprimir na X5»), mostra-o e imprime-o. */
@SuppressLint("SetTextI18n")
class PartilhaActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var txtEstado: TextView
    private lateinit var barra: ProgressBar
    private lateinit var btnImprimir: Button
    private lateinit var btnEscolher: Button
    private lateinit var imagem: ImageView
    private var talao: Talao.Resultado? = null
    private var aEscolher = false

    /** Ao voltar do ecrã de escolha da impressora, imprime logo (sem ter de partilhar outra vez). */
    override fun onResume() {
        super.onResume()
        if (aEscolher && prefs.endereco != null) {
            aEscolher = false
            btnEscolher.visibility = View.GONE
            imprimir()
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        txtEstado = TextView(this).apply { textSize = 16f; setTextColor(Color.rgb(20, 32, 43)); text = "A preparar a impressão…" }
        barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; isIndeterminate = true }
        btnImprimir = Button(this).apply { text = "Imprimir de novo"; isEnabled = false; setOnClickListener { imprimir() } }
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
        imagem = ImageView(this).apply {
            adjustViewBounds = true
            setBackgroundColor(Color.WHITE)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val cabecalho = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
            addView(txtEstado); addView(barra); addView(botoes)
        }
        val previsao = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(220, 224, 228))
            addView(LinearLayout(this@PartilhaActivity).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(16), dp(12), dp(16), dp(24))
                addView(imagem, LinearLayout.LayoutParams(dp(300), LinearLayout.LayoutParams.WRAP_CONTENT))
            })
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(cabecalho)
            addView(previsao, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(Rodape.criar(this@PartilhaActivity))
        })

        val uri = ficheiro(intent) ?: run { estado("Não recebi nenhum ficheiro."); return }
        val mime = intent.type
        Thread {
            try {
                val r = Talao.preparar(Talao.carregar(this, uri, mime))
                talao = r
                runOnUiThread { imagem.setImageBitmap(r.previsao) }
                runOnUiThread { imprimir() }
            } catch (e: Exception) {
                estado(e.message ?: "Não consegui ler o ficheiro partilhado.")
                runOnUiThread { barra.visibility = View.GONE }
            }
        }.start()
    }

    private fun ficheiro(i: Intent): Uri? = when (i.action) {
        Intent.ACTION_SEND ->
            if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") (i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
        Intent.ACTION_VIEW -> i.data
        else -> null
    }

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
        btnImprimir.isEnabled = false
        barra.visibility = View.VISIBLE
        barra.isIndeterminate = true
        estado("A ligar a ${prefs.nome ?: "impressora"}…")
        Thread {
            val lig = Impressora.nova(this)
            try {
                lig.imprimir(end, t.pontos, t.altura, prefs.densidade, prefs.avancoMm) { f ->
                    runOnUiThread { barra.isIndeterminate = false; barra.progress = (f * 100).toInt() }
                    estado("A imprimir… ${(f * 100).toInt()}%")
                }
                estado("Impresso. ✔")
            } catch (e: Exception) {
                estado(e.message ?: "Erro ao imprimir.")
            } finally {
                lig.fechar()
                Impressora.ocupada = false
                runOnUiThread { btnImprimir.isEnabled = true; barra.visibility = View.GONE }
            }
        }.start()
    }

    override fun onRequestPermissionsResult(pedido: Int, permissoes: Array<out String>, resultados: IntArray) {
        if (Permissoes.tem(this)) imprimir()
        else { estado("Sem a permissão de Bluetooth a app não consegue imprimir."); barra.visibility = View.GONE }
    }
}
