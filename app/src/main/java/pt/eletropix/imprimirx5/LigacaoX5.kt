package pt.eletropix.imprimirx5

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Ligação Bluetooth LE à X5. Todos os métodos são bloqueantes: chamar numa thread de fundo.
 * (As permissões são verificadas pelas atividades antes de chegar aqui.)
 */
@SuppressLint("MissingPermission")
class LigacaoX5(context: Context) {
    data class Estado(val semPapel: Boolean, val tampaAberta: Boolean, val quente: Boolean, val bateriaFraca: Boolean)

    companion object {
        fun u(n: Int): UUID = UUID.fromString(String.format("0000%04x-0000-1000-8000-00805f9b34fb", n))

        /** Serviços conhecidos destas impressoras → característica de escrita. A X5 usa normalmente 0xAE30. */
        val ESCRITA: Map<UUID, UUID> = linkedMapOf(
            u(0xae30) to u(0xae01), u(0xaf30) to u(0xae01), u(0xae00) to u(0xae01),
            u(0xff00) to u(0xff02), u(0xab00) to u(0xab01), u(0xffe0) to u(0xffe1), u(0x18f0) to u(0x2af1),
        )
        private val CCCD = u(0x2902)
        private val GENERICOS = setOf(u(0x1800), u(0x1801), u(0x180a))
    }

    private val ctx = context.applicationContext
    private var gatt: BluetoothGatt? = null
    private var escrita: BluetoothGattCharacteristic? = null
    private var tamPacote = 20
    @Volatile private var pausado = false
    @Volatile private var ligado = false
    private var latchLigado = CountDownLatch(1)
    private var latchServicos = CountDownLatch(1)
    private var latchMtu = CountDownLatch(1)
    private val operacao = Semaphore(0)
    @Volatile private var aoEstado: ((Estado) -> Unit)? = null

    val estaLigado: Boolean get() = ligado && escrita != null

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, novoEstado: Int) {
            if (novoEstado == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                ligado = true
            } else {
                ligado = false
                escrita = null
                operacao.release() // desbloqueia uma escrita à espera
            }
            latchLigado.countDown()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { latchServicos.countDown() }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) tamPacote = minOf(mtu - 3, 120) // MTU do modelo X5: 123
            latchMtu.countDown()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { operacao.release() }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { operacao.release() }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, valor: ByteArray) { notificacao(valor) }

        @Deprecated("Android 12 e anteriores")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION") val v = c.value ?: return
            notificacao(v)
        }
    }

    fun ligar(endereco: String) {
        if (estaLigado) return
        fechar()
        val adaptador = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            ?: throw Exception("Este telemóvel não tem Bluetooth.")
        if (!adaptador.isEnabled) throw Exception("Ligue o Bluetooth do telemóvel.")
        val dispositivo = adaptador.getRemoteDevice(endereco)

        latchLigado = CountDownLatch(1); latchServicos = CountDownLatch(1); latchMtu = CountDownLatch(1)
        tamPacote = 20
        pausado = false
        val g = dispositivo.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
        gatt = g
        if (!latchLigado.await(15, TimeUnit.SECONDS) || !ligado) {
            fechar()
            throw Exception("Não consegui ligar à impressora. Confirme que está ligada, perto, e que não está ligada a outro telemóvel ou ao browser.")
        }
        if (g.requestMtu(123)) latchMtu.await(3, TimeUnit.SECONDS)
        if (!g.discoverServices() || !latchServicos.await(10, TimeUnit.SECONDS)) {
            fechar(); throw Exception("A impressora não respondeu.")
        }

        // Escolhe o canal de impressão: primeiro os serviços conhecidos, depois qualquer um com escrita
        val ordem = ESCRITA.keys.toList()
        val servicos = g.services.filter { it.uuid !in GENERICOS }
            .sortedBy { s -> ordem.indexOf(s.uuid).let { if (it < 0) 99 else it } }
        val podeEscrever = { c: BluetoothGattCharacteristic ->
            (c.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or BluetoothGattCharacteristic.PROPERTY_WRITE)) != 0
        }
        var servico: BluetoothGattService? = null
        for (s in servicos) {
            val c = s.characteristics.firstOrNull { it.uuid == ESCRITA[s.uuid] && podeEscrever(it) }
                ?: s.characteristics.firstOrNull(podeEscrever)
            if (c != null) { servico = s; escrita = c; break }
        }
        if (servico == null) {
            fechar(); throw Exception("Esta impressora não tem um canal de impressão conhecido. É mesmo a X5?")
        }

        // Notificações: controlo de fluxo (buffer cheio/vazio) e estado do papel
        for (c in servico.characteristics) {
            if ((c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0) continue
            g.setCharacteristicNotification(c, true)
            val d = c.getDescriptor(CCCD) ?: continue
            operacao.drainPermits()
            val ok = if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(d)
            }
            if (ok) operacao.tryAcquire(2, TimeUnit.SECONDS)
        }
    }

    private fun escreverPacote(dados: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = escrita ?: return false
        val tipo = if ((c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        operacao.drainPermits()
        repeat(100) {
            val ok = if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, dados, tipo) == BluetoothStatusCodes.SUCCESS
            } else {
                c.writeType = tipo
                @Suppress("DEPRECATION")
                c.value = dados
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
            if (ok) return operacao.tryAcquire(3, TimeUnit.SECONDS) && ligado
            Thread.sleep(10) // pilha Bluetooth ocupada: tenta de novo
        }
        return false
    }

    fun escrever(dados: ByteArray, progresso: ((Float) -> Unit)? = null) {
        var o = 0
        while (o < dados.size) {
            var espera = 0
            while (pausado && espera++ < 500) Thread.sleep(10)
            if (!estaLigado) throw Exception("A impressora desligou-se a meio da impressão.")
            val fim = minOf(o + tamPacote, dados.size)
            if (!escreverPacote(dados.copyOfRange(o, fim))) throw Exception("Falha a enviar dados para a impressora.")
            Thread.sleep(6)
            o = fim
            progresso?.invoke(o.toFloat() / dados.size)
        }
    }

    /** Pede o estado; devolve null se a impressora não responder a tempo. */
    fun estado(): Estado? {
        val latch = CountDownLatch(1)
        var resultado: Estado? = null
        aoEstado = { resultado = it; latch.countDown() }
        escrever(X5.PEDIR_ESTADO)
        latch.await(1, TimeUnit.SECONDS)
        aoEstado = null
        return resultado
    }

    /** Liga e pergunta o estado (papel, tampa, temperatura, bateria). */
    fun verificar(endereco: String): Estado? {
        ligar(endereco)
        return estado()
    }

    private fun confirmarPronta() {
        estado()?.let { e ->
            if (e.semPapel) throw Exception("A impressora está sem papel.")
            if (e.tampaAberta) throw Exception("A tampa da impressora está aberta.")
            if (e.quente) throw Exception("A impressora está demasiado quente. Espere um pouco.")
            if (e.bateriaFraca) throw Exception("Bateria da impressora fraca. Ponha-a a carregar.")
        }
    }

    /** progresso: (cópia atual, 1-based; fração total 0..1) */
    fun imprimir(
        endereco: String, pontos: BooleanArray, altura: Int, densidade: Int, avancoMm: Int,
        copias: Int = 1, progresso: ((Int, Float) -> Unit)? = null,
    ) {
        ligar(endereco)
        val dados = X5.comandos(pontos, altura, densidade, avancoMm)
        val n = copias.coerceIn(1, 20)
        for (k in 0 until n) {
            confirmarPronta()
            pausado = false
            escrever(dados) { f -> progresso?.invoke(k + 1, (k + f) / n) }
            Thread.sleep(300) // deixa chegar os últimos pacotes antes de continuar/desligar
        }
    }

    private fun notificacao(d: ByteArray) {
        var i = 0
        while (i + 7 < d.size) {
            if (d[i] == 0x51.toByte() && d[i + 1] == 0x78.toByte()) {
                val cmd = d[i + 2].toInt() and 0xff
                val v = d[i + 6].toInt() and 0xff
                if (cmd == 0xae) {
                    pausado = v == 0x10 // 10 = buffer cheio, 00 = pode continuar
                } else if (cmd == 0xa3) {
                    aoEstado?.invoke(Estado((v and 1) != 0, (v and 2) != 0, (v and 4) != 0, (v and 8) != 0))
                }
            }
            i++
        }
    }

    fun fechar() {
        val g = gatt
        gatt = null
        escrita = null
        ligado = false
        try { g?.disconnect() } catch (_: Exception) {}
        try { g?.close() } catch (_: Exception) {}
    }
}
