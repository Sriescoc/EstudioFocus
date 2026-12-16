package com.estudio.focus.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.estudio.focus.data.Store
import com.estudio.focus.model.AppState
import com.estudio.focus.model.Course

class CourseActivity : Activity() {

    private lateinit var state: AppState
    private lateinit var course: Course
    private lateinit var chipsHost: LinearLayout
    private lateinit var tvCounts: TextView
    private lateinit var bar: BarView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.Color.ink0
        window.navigationBarColor = Theme.Color.ink0
        window.sharedElementsUseOverlay = true
        state = Store.load(this)
        val id = intent.getStringExtra("courseId")
        val found = state.course(id)
        if (found == null) {
            finish()
            return
        }
        course = found
        setContentView(build())
    }

    private fun build(): View {
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(28))
        }
        scroll.addView(col)

        // Portada con la imagen del ramo
        val cover = android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(190)
            )
        }
        val img = Images.cover(this, course.id, 190).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            transitionName = "ramo-${course.id}"
        }
        cover.addView(img)
        val scrim = View(this).apply {
            // Velo solido solo abajo: sin degradados, el texto se sigue leyendo sobre la foto.
            background = rounded(0xB308080F.toInt(), 0)
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ).apply { gravity = android.view.Gravity.BOTTOM; height = dp(140) }
        }
        cover.addView(scrim)

        val back = FrameLayout(this).apply {
            background = pressable(outlined(0x66000000, 40, 1f, 0x33FFFFFF))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            isClickable = true
            setOnClickListener { finish() }
            addView(AppIcon(this@CourseActivity, AppIcon.BACK).apply {
                tint = Theme.Color.textHi
            })
        }
        val backLp = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(dp(16), dp(42), 0, 0)
        }
        cover.addView(back, backLp)

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titles.addView(label(course.shortName.uppercase(), Theme.Type.label, course.accent, true, 0.14f))
        titles.addView(label(course.name, Theme.Type.title, Theme.Color.textHi, true).apply { setPadding(0, dp(4), 0, 0) })
        val titlesLp = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(dp(18), 0, dp(18), dp(16))
            gravity = Gravity.BOTTOM
        }
        cover.addView(titles, titlesLp)
        col.addView(cover)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), 0)
        }
        col.addView(body)

        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = outlined(Theme.surface, Theme.R.card, 1f, Theme.stroke)
            setPadding(dp(Theme.Sp.l), dp(Theme.Sp.l), dp(Theme.Sp.l), dp(Theme.Sp.l))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(Theme.Sp.m) }
        }
        val head = row()
        head.addView(label("Avance del ramo", Theme.T.body, Theme.text, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        tvCounts = label("", Theme.T.h2, Theme.accent, true)
        head.addView(tvCounts)
        stats.addView(head)
        bar = BarView(this).apply {
            startColor = Theme.accent
            endColor = Theme.accent
        }
        stats.addView(bar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(8)
        ).apply { topMargin = dp(10) })
        val detail = label("", Theme.Type.caption, Theme.Color.textMid).apply { setPadding(0, dp(8), 0, 0) }
        detail.tag = "detail"
        stats.addView(detail)
        body.addView(stats)

        chipsHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(chipsHost)

        refresh()
        return scroll
    }

    private fun refresh() {
        chipsHost.removeAllViews()
        val faltan = course.faltan
        tvCounts.text = "${course.pct}%"
        bar.progress = course.pct / 100f
        val statsCard = chipsHost.parent as? LinearLayout
        statsCard?.findViewWithTag<TextView>("detail")?.text =
            "${course.clasesHechas}/${course.totalClases} clases · ${course.ayudantiasHechas}/${course.totalAyudantias} ayudantías · faltan $faltan"

        chipsHost.addView(sectionTitle("Clases", course.clasesHechas, course.totalClases))
        chipsHost.addView(chipGrid(course.totalClases, course.doneClases) { n ->
            state.addMark(if (course.toggleClase(n)) 1 else -1)
        })
        if (course.totalAyudantias > 0) {
            chipsHost.addView(sectionTitle("Ayudantías", course.ayudantiasHechas, course.totalAyudantias))
            chipsHost.addView(
                chipGrid(course.totalAyudantias, course.doneAyudantias) { n ->
                    state.addMark(if (course.toggleAyudantia(n)) 1 else -1)
                }
            )
        }
        chipsHost.addView(
            label(
                "Marca lo que ya viste. El porcentaje es simple: ítems marcados sobre el total del ramo.",
                Theme.T.label, Theme.textDim
            ).apply { setPadding(0, dp(14), 0, dp(4)) }
        )
    }

    private fun sectionTitle(title: String, done: Int, total: Int): View {
        val row = row().apply { setPadding(0, dp(10), 0, dp(10)) }
        row.addView(label(title, Theme.T.h2, Theme.text, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(label("$done de $total", Theme.T.label, Theme.textDim, true))
        return row
    }

    private fun chipGrid(total: Int, done: Set<Int>, toggle: (Int) -> Unit): View {
        val host = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val perRow = 5
        var i = 1
        while (i <= total) {
            val row = row()
            for (k in 0 until perRow) {
                val n = i + k
                if (n > total) break
                row.addView(chip(n, done.contains(n)) {
                    toggle(n)
                    Store.save(this, state)
                    refresh()
                })
            }
            host.addView(row)
            i += perRow
        }
        return host
    }

    private fun chip(n: Int, isDone: Boolean, onClick: () -> Unit): View {
        val host = FrameLayout(this).apply {
            background = pressable(
                if (isDone) rounded(Theme.accent, Theme.R.inner)
                else outlined(Theme.surfaceHi, Theme.R.inner, 1f, Theme.stroke)
            )
            isClickable = true
            setOnClickListener {
                it.animate().scaleX(0.88f).scaleY(0.88f)
                    .setDuration(Theme.Motion.dur(this@CourseActivity, Theme.Motion.press)).withEndAction {
                        it.animate().scaleX(1f).scaleY(1f)
                            .setDuration(Theme.Motion.dur(this@CourseActivity, Theme.Motion.fast)).start()
                    }.start()
                onClick()
            }
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(46)).apply {
                marginEnd = dp(8)
                bottomMargin = dp(8)
            }
        }
        if (isDone) {
            host.addView(AppIcon(this, AppIcon.CHECK).apply {
                tint = 0xFF08080F.toInt()
                sizeDp = 18
                layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            })
        } else {
            host.addView(label(n.toString(), Theme.Type.bodyStrong, Theme.Color.textMid, true).apply {
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            })
        }
        return host
    }
}
