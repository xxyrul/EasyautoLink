package dev.caraalink.video

import android.app.Presentation
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import dev.caraalink.R

enum class CarScreen { WAITING, STARTING, NOT_RESPONDING, CLOSED }

/** Full-screen driving-safe car message shown whenever Android Auto isn't on the car screen. */
class CarStatusPresentation(
    context: Context,
    display: Display,
    private val screen: CarScreen,
    private val onOpenAa: () -> Unit,
) : Presentation(context, display) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(48), dp(36), dp(48), dp(36))
        }
        val title = when (screen) {
            CarScreen.WAITING -> R.string.car_waiting_title
            CarScreen.STARTING -> R.string.car_starting
            CarScreen.NOT_RESPONDING -> R.string.car_not_responding_title
            CarScreen.CLOSED -> R.string.car_closed_title
        }
        val needsDriver = screen == CarScreen.WAITING || screen == CarScreen.NOT_RESPONDING

        column.addView(text(R.string.app_name, 14f, ACCENT, bold = true).apply {
            letterSpacing = 0.08f
            layoutParams = spaced(top = 0)
        })
        column.addView(text(title, 32f, if (needsDriver) AMBER else TEXT, bold = true), spaced(top = dp(12)))
        when (screen) {
            CarScreen.WAITING -> {
                column.addView(text(R.string.car_waiting_body, 19f, MUTED))
                column.addView(menuHint(R.string.menu_start_server))
            }
            CarScreen.NOT_RESPONDING -> {
                column.addView(text(R.string.car_not_responding_body, 19f, MUTED))
                column.addView(menuHint(R.string.menu_stop_server, R.string.menu_start_server))
            }
            CarScreen.STARTING -> column.addView(
                ProgressBar(context).apply { indeterminateTintList = ColorStateList.valueOf(ACCENT) },
                spaced(dp(52), dp(52), top = dp(24)),
            )
            CarScreen.CLOSED -> column.addView(openButton(), spaced(top = dp(24)))
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(36), dp(28), dp(36), dp(28))
            background = GradientDrawable().apply {
                setColor(SURFACE)
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), BORDER)
            }
            addView(column)
        }
        setContentView(FrameLayout(context).apply {
            setBackgroundColor(BACKGROUND)
            setPadding(dp(32), dp(24), dp(32), dp(24))
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        })
    }

    private fun text(res: Int, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        setText(res)
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
        layoutParams = spaced()
    }

    /** The menu button followed by the menu item(s) to tap, highlighted. */
    private fun menuHint(vararg items: Int) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        layoutParams = spaced(top = dp(24))
        addView(chip("⋮", TEXT, TRACK))
        for (item in items) {
            addView(arrow())
            addView(chip(context.getString(item), ACCENT, HIGHLIGHT))
        }
    }

    private fun chip(label: String, fg: Int, bg: Int) = TextView(context).apply {
        text = label
        textSize = 18f
        setTextColor(fg)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(20), dp(12), dp(20), dp(12))
        background = GradientDrawable().apply { setColor(bg); cornerRadius = dp(16).toFloat() }
    }

    private fun arrow() = TextView(context).apply {
        text = "→"
        textSize = 20f
        setTextColor(MUTED)
        setPadding(dp(12), 0, dp(12), 0)
    }

    private fun openButton(label: Int = R.string.car_open_aa) = TextView(context).apply {
        setText(label)
        textSize = 21f
        setTextColor(ON_ACCENT)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(44), dp(18), dp(44), dp(18))
        background = GradientDrawable().apply { setColor(ACCENT); cornerRadius = dp(40).toFloat() }
        isClickable = true
        setOnClickListener { onOpenAa() }
    }

    private fun spaced(width: Int = ViewGroup.LayoutParams.WRAP_CONTENT, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT, top: Int = dp(16)) =
        LinearLayout.LayoutParams(width, height).apply { topMargin = top }

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics,
    ).toInt()

    private companion object {
        val BACKGROUND = Color.parseColor("#0B0F12")
        val SURFACE = Color.parseColor("#141A1E")
        val BORDER = Color.parseColor("#222D33")
        val TRACK = Color.parseColor("#1C272D")
        val HIGHLIGHT = Color.parseColor("#103330")
        val ACCENT = Color.parseColor("#2DD4BF")
        val ON_ACCENT = Color.parseColor("#042320")
        val MUTED = Color.parseColor("#8AA3A8")
        val TEXT = Color.parseColor("#EAF2F3")
        val AMBER = Color.parseColor("#FBBF24")
    }
}
