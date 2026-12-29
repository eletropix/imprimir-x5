package pt.eletropix.imprimirx5

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/** Ecrã principal: escolher a impressora, densidade, avanço do papel e talão de teste. */
@SuppressLint("MissingPermission", "SetTextI18n")
class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var txtImpressora: TextView
    private lateinit var txtEstado: TextView
    private lateinit var lista: LinearLayout
    private lateinit var btnProcurar: Button
    private lateinit var btnTeste: Button
    private val handler = Handler(Looper.getMainLooper())
    private var aProcurar = false
    private val vistos = mutableSetOf<String>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun texto(t: String, tam: Float = 15f, negrito: Boolean = false) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.rgb(20, 32, 43))
        if (negrito) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(6), 0, dp(6))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(24)) }
        raiz.addView(texto("Impressora", 18f, true).apply { setPadding(0, 0, 0, dp(4)) })
        txtImpressora = texto("")
        raiz.addView(txtImpressora)
        btnProcurar = Button(this).apply { text = "Procurar impressora"; setOnClickListener { procurar() } }
        raiz.addView(btnProcurar)
        lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        raiz.addView(lista)

        raiz.addView(texto("Impressão", 18f, true).apply { setPadding(0, dp(18), 0, dp(4)) })
        val txtDens = texto("")
        raiz.addView(txtDens)
        raiz.addView(SeekBar(this).apply {
            max = 6; progress = prefs.densidade - 1
            txtDens.text = "Densidade: ${prefs.densidade} (4 = normal; mais alto = mais escuro)"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) {
                    prefs.densidade = v + 1
                    txtDens.text = "Densidade: ${v + 1} (4 = normal; mais alto = mais escuro)"
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
        val txtAv = texto("")
        raiz.addView(txtAv)
        raiz.addView(SeekBar(this).apply {
            max = 40; progress = prefs.avancoMm
            txtAv.text = "Avanço do papel no fim: ${prefs.avancoMm} mm (para cortar na serrilha)"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) {
                    prefs.avancoMm = v
                    txtAv.text = "Avanço do papel no fim: $v mm (para cortar na serrilha)"
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
        btnTeste = Button(this).apply { text = "Imprimir teste"; setOnClickListener { teste() } }
        raiz.addView(btnTeste)
        txtEstado = texto("", 14f)
        raiz.addView(txtEstado)

        raiz.addView(texto("Apoiar", 18f, true).apply { setPadding(0, dp(18), 0, dp(4)) })
        raiz.addView(texto("A aplicação é gratuita. Se lhe é útil e quiser apoiar o desenvolvimento:", 14f))
        raiz.addView(Button(this).apply {
            text = "☕  Apoiar no Ko-fi"
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(0xFF, 0x5E, 0x5B)); cornerRadius = dp(8).toFloat()
            }
            setOnClickListener {
                try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://ko-fi.com/eletropix"))) } catch (_: Exception) {}
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(4) })

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(ScrollView(this@MainActivity).apply { addView(raiz) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(Rodape.criar(this@MainActivity))
        })
        mostrarImpressora()
    }

    companion object { const val EXTRA_ESCOLHER = "escolher" }

    private fun mostrarImpressora() {
        txtImpressora.text = prefs.endereco?.let { "Escolhida: ${prefs.nome ?: "?"} ($it)" }
            ?: "Nenhuma impressora escolhida. Ligue a X5 e toque em «Procurar impressora»."
    }

    private fun estado(t: String) = runOnUiThread { txtEstado.text = t }

    // ---------- Procurar ----------
    private val scanCb = object : ScanCallback() {
        override fun onScanResult(tipo: Int, r: ScanResult) {
            val nome = r.scanRecord?.deviceName ?: r.device.name ?: return
            val end = r.device.address
            if (!vistos.add(end)) return
            val x5 = nome.startsWith("X5", ignoreCase = true)
            val b = Button(this@MainActivity).apply {
                text = "$nome\n$end"
                isAllCaps = false
                if (x5) setTypeface(typeface, Typeface.BOLD)
                setOnClickListener {
                    pararProcura()
                    prefs.endereco = end; prefs.nome = nome
                    // Veio da partilha: volta logo ao ficheiro, que imprime sozinho.
                    if (intent.getBooleanExtra(EXTRA_ESCOLHER, false)) { finish(); return@setOnClickListener }
                    lista.removeAllViews()
                    mostrarImpressora()
                    estado("Impressora guardada. Faça um teste para confirmar.")
                }
            }
            if (x5) lista.addView(b, 0) else lista.addView(b)
        }

        override fun onScanFailed(erro: Int) { estado("Falha a procurar dispositivos (código $erro).") }
    }

    private fun procurar() {
        if (!Permissoes.garantir(this, 1)) return
        val ad = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (ad == null || !ad.isEnabled) { estado("Ligue o Bluetooth do telemóvel."); return }
        val scanner = ad.bluetoothLeScanner ?: run { estado("Bluetooth indisponível."); return }
        vistos.clear(); lista.removeAllViews()
        aProcurar = true
        btnProcurar.isEnabled = false
        estado("A procurar… (a X5 tem de estar ligada e não pode estar ligada a outra app ou ao browser)")
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCb)
        handler.postDelayed({ pararProcura(); if (lista.childCount == 0) estado("Não encontrei nenhuma impressora.") else estado("Toque na impressora (a X5 aparece primeiro, a negrito).") }, 10_000)
    }

    private fun pararProcura() {
        if (!aProcurar) return
        aProcurar = false
        handler.removeCallbacksAndMessages(null)
        btnProcurar.isEnabled = true
        try { (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeScanner?.stopScan(scanCb) } catch (_: Exception) {}
    }

    override fun onPause() { super.onPause(); pararProcura() }

    // ---------- Teste ----------
    private fun teste() {
        val end = prefs.endereco ?: run { estado("Escolha primeiro a impressora."); return }
        if (!Permissoes.garantir(this, 2)) return
        if (Impressora.ocupada) return
        Impressora.ocupada = true
        btnTeste.isEnabled = false
        estado("A ligar à impressora…")
        Thread {
            val lig = Impressora.nova(this)
            try {
                val t = Talao.teste(prefs.densidade)
                lig.imprimir(end, t.pontos, t.altura, prefs.densidade, prefs.avancoMm) { f -> estado("A imprimir… ${(f * 100).toInt()}%") }
                estado("Teste enviado. ✔")
            } catch (e: Exception) {
                estado(e.message ?: "Erro ao imprimir.")
            } finally {
                lig.fechar()
                Impressora.ocupada = false
                runOnUiThread { btnTeste.isEnabled = true }
            }
        }.start()
    }

    override fun onRequestPermissionsResult(pedido: Int, permissoes: Array<out String>, resultados: IntArray) {
        if (!Permissoes.tem(this)) { estado("Sem a permissão de Bluetooth a app não consegue imprimir."); return }
        if (pedido == 1) procurar() else if (pedido == 2) teste()
    }
}
