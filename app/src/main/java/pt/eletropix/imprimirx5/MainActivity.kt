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
import android.widget.Switch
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
    private lateinit var btnVerificar: Button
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
        val txtCop = texto("")
        raiz.addView(txtCop)
        raiz.addView(SeekBar(this).apply {
            max = 9; progress = prefs.copias - 1
            txtCop.text = "Cópias: ${prefs.copias}"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) {
                    prefs.copias = v + 1
                    txtCop.text = "Cópias: ${v + 1}"
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
        val txtEsc = texto("")
        raiz.addView(txtEsc)
        fun descEscuro(e: Int) = "Claro / escuro: ${if (e > 0) "+" else ""}$e " +
            (if (e < 0) "(mais claro)" else if (e > 0) "(mais escuro: apanha cinzentos e texto fino)" else "(normal)")
        raiz.addView(SeekBar(this).apply {
            max = 6; progress = prefs.escuro + 3
            txtEsc.text = descEscuro(prefs.escuro)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, u: Boolean) {
                    prefs.escuro = v - 3
                    txtEsc.text = descEscuro(v - 3)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
        raiz.addView(Switch(this).apply {
            text = "Imprimir logo ao partilhar"
            textSize = 15f; setTextColor(Color.rgb(20, 32, 43))
            isChecked = prefs.imprimirLogo
            setPadding(0, dp(10), 0, dp(2))
            setOnCheckedChangeListener { _, v -> prefs.imprimirLogo = v }
        })
        raiz.addView(texto("Desligado: ao partilhar abre primeiro a pré-visualização com as opções, e só imprime quando tocar em «Imprimir».", 13f).apply {
            setTextColor(Color.rgb(0x59, 0x62, 0x6b))
        })

        btnTeste = Button(this).apply { text = "Imprimir teste"; setOnClickListener { teste() } }
        raiz.addView(btnTeste)
        btnVerificar = Button(this).apply { text = "Verificar impressora (papel, bateria…)"; isAllCaps = false; setOnClickListener { verificar() } }
        raiz.addView(btnVerificar)
        txtEstado = texto("", 14f)
        raiz.addView(txtEstado)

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
                lig.imprimir(end, t.pontos, t.altura, prefs.densidade, prefs.avancoMm) { _, f -> estado("A imprimir… ${(f * 100).toInt()}%") }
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

    // ---------- Verificar ----------
    private fun verificar() {
        val end = prefs.endereco ?: run { estado("Escolha primeiro a impressora."); return }
        if (!Permissoes.garantir(this, 3)) return
        if (Impressora.ocupada) return
        Impressora.ocupada = true
        btnVerificar.isEnabled = false
        estado("A ligar à impressora…")
        Thread {
            val lig = Impressora.nova(this)
            try {
                val e = lig.verificar(end)
                if (e == null) estado("Ligada, mas a impressora não respondeu ao pedido de estado.")
                else estado(
                    "${prefs.nome ?: "Impressora"}: ligada ✔\n" +
                        "Papel: ${if (e.semPapel) "FALTA ✘" else "OK"}\n" +
                        "Tampa: ${if (e.tampaAberta) "ABERTA ✘" else "fechada"}\n" +
                        "Temperatura: ${if (e.quente) "QUENTE ✘ (espere um pouco)" else "OK"}\n" +
                        "Bateria: ${if (e.bateriaFraca) "FRACA ✘ (ponha a carregar)" else "OK"}"
                )
            } catch (e: Exception) {
                estado(e.message ?: "Erro ao ligar.")
            } finally {
                lig.fechar()
                Impressora.ocupada = false
                runOnUiThread { btnVerificar.isEnabled = true }
            }
        }.start()
    }

    override fun onRequestPermissionsResult(pedido: Int, permissoes: Array<out String>, resultados: IntArray) {
        if (!Permissoes.tem(this)) { estado("Sem a permissão de Bluetooth a app não consegue imprimir."); return }
        when (pedido) { 1 -> procurar(); 2 -> teste(); 3 -> verificar() }
    }
}
