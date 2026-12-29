package pt.eletropix.imprimirx5

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Rodapé «● Desenvolvido por EletroPix.pt», igual ao das outras aplicações eletropix.pt. */
object Rodape {
    private const val VERMELHO = 0xFFFF2414.toInt()
    private const val LARANJA = 0xFFFF8A00.toInt()
    private const val VERDE = 0xFF0C7D40.toInt()
    private const val MUTED = 0xFF59626B.toInt()
    private const val LINHA = 0xFFC3CCD4.toInt()

    fun criar(a: Activity): View {
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val led = View(a).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(VERMELHO) }
        }
        val txt = TextView(a).apply { text = "Desenvolvido por"; textSize = 13f; setTextColor(MUTED) }
        val link = object : TextView(a) {
            // Sublinhado verde e grosso, como no CSS (text-decoration-color: verde; thickness: 2px).
            override fun onDraw(c: android.graphics.Canvas) {
                super.onDraw(c)
                val y = baseline + dp(3).toFloat()
                val p = Paint().apply { color = VERDE; strokeWidth = dp(2).toFloat() }
                c.drawLine(paddingLeft.toFloat(), y, (width - paddingRight).toFloat(), y, p)
            }
        }.apply {
            text = "EletroPix.pt"; textSize = 13f; setTextColor(LARANJA)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(5))
            setOnClickListener {
                try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://eletropix.pt"))) } catch (_: Exception) {}
            }
        }

        return LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(12), dp(20), dp(12))
            // Fundo branco com linha cinzenta em cima.
            background = LayerDrawable(arrayOf(
                GradientDrawable().apply { setColor(LINHA) },
                GradientDrawable().apply { setColor(Color.WHITE) },
            )).apply { setLayerInset(1, 0, dp(1), 0, 0) }
            addView(led, LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(8) })
            addView(txt, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
            addView(link)
        }
    }
}
