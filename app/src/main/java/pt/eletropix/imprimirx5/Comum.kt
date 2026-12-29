package pt.eletropix.imprimirx5

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** Definições guardadas no telemóvel. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("x5", Context.MODE_PRIVATE)
    var endereco: String?
        get() = sp.getString("endereco", null)
        set(v) = sp.edit().putString("endereco", v).apply()
    var nome: String?
        get() = sp.getString("nome", null)
        set(v) = sp.edit().putString("nome", v).apply()
    var densidade: Int
        get() = sp.getInt("densidade", 4)
        set(v) = sp.edit().putInt("densidade", v).apply()
    var avancoMm: Int
        get() = sp.getInt("avanco", 15)
        set(v) = sp.edit().putInt("avanco", v).apply()
}

object Permissoes {
    val necessarias: Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun tem(a: Activity) = necessarias.all { a.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Devolve true se já tem; senão pede e devolve false (a resposta chega a onRequestPermissionsResult). */
    fun garantir(a: Activity, pedido: Int): Boolean {
        if (tem(a)) return true
        a.requestPermissions(necessarias, pedido)
        return false
    }
}

/** Uma só ligação para toda a app (imprimir duas coisas ao mesmo tempo não faz sentido). */
object Impressora {
    @Volatile var ocupada = false
    fun nova(ctx: Context) = LigacaoX5(ctx)
}
