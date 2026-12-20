package dev.freedive

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// The test APK runs this screen without the target app's Kotlin runtime.
class GuideLabelsActivity : Activity(), View.OnClickListener {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (intent.getBooleanExtra("longList", false)) {
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            for (index in 1..14) {
                val row = TextView(this).apply {
                    text = when (index) {
                        1 -> "Start"
                        10 -> "Blue Reef"
                        else -> "Row $index"
                    }
                }
                list.addView(row, MATCH_PARENT, resources.displayMetrics.heightPixels / 4)
            }
            setContentView(ScrollView(this).apply {
                fitsSystemWindows = true
                addView(list)
            })
            return
        }
        if (intent.getBooleanExtra("privateEditor", false)) {
            setContentView(EditText(this).apply {
                hint = "Senha"
                fitsSystemWindows = true
                showSoftInputOnFocus = false
            })
            return
        }
        if (intent.getBooleanExtra("unrelatedChange", false)) {
            val group = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                fitsSystemWindows = true
            }
            val counter = TextView(this).apply { text = "One" }
            group.addView(Button(this).apply {
                text = "Search"
                isAllCaps = false
                setOnClickListener { counter.text = "Two" }
            })
            group.addView(Button(this).apply {
                text = "Find"
                isAllCaps = false
                setOnClickListener(this@GuideLabelsActivity)
            })
            group.addView(counter)
            setContentView(group)
            return
        }
        val editQuery = intent.getBooleanExtra("editedLookup", false)
        if (editQuery || intent.getBooleanExtra("delayedLookup", false)) {
            val form = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                fitsSystemWindows = true
                isFocusableInTouchMode = true
                requestFocus()
            }
            val query = EditText(this).apply {
                hint = "Search"
                showSoftInputOnFocus = false
            }
            val status = TextView(this)
            val row = LinearLayout(this).apply {
                visibility = View.GONE
                addView(TextView(this@GuideLabelsActivity).apply { text = "Blue Reef" })
                addView(TextView(this@GuideLabelsActivity).apply { text = "3:48" })
            }
            form.addView(query)
            form.addView(Button(this).apply {
                text = "Find"
                isAllCaps = false
                setOnClickListener {
                    if ("Blue Reef".equals(query.text.toString())) {
                        status.text = "Loading"
                        if (editQuery) query.setText("Another song")
                        row.postDelayed({
                            status.text = "One track"
                            row.visibility = View.VISIBLE
                        }, 2200)
                    }
                }
            })
            form.addView(status)
            form.addView(row)
            setContentView(form)
            return
        }
        if (intent.getBooleanExtra("searchEditors", false)) {
            val fields = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                fitsSystemWindows = true
                isFocusableInTouchMode = true
                requestFocus()
            }
            fields.addView(EditText(this).apply { hint = "搜索" })
            fields.addView(EditText(this).apply { hint = "Search" })
            fields.addView(EditText(this).apply {
                hint = "Search"
                setText("Golden Hour")
                contentDescription = "Golden Hour"
            })
            fields.addView(EditText(this).apply { hint = "Buscar" })
            fields.addView(EditText(this).apply { hint = "Expand" })
            fields.addView(Button(this).apply {
                text = "Elimina"
                isAllCaps = false
                setOnClickListener(this@GuideLabelsActivity)
            })
            setContentView(fields)
            return
        }
        val rows = arrayOf(
            arrayOf("Tile 1", "Network & internet", "Tile 3"),
            arrayOf("Tile 4", "Tile 5", "Tile 6"),
            arrayOf("Tile 7", "Tile 8", "Weekend"),
            arrayOf("Tile 9", "Tile 10", "Tile 11"),
            arrayOf("Tile 12", "Tile 13", "Tile 14"),
            arrayOf("Tile 15", "Camera", "WEEKEND"),
            arrayOf("Password", "Open camera", "验证码")
        )
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }
        for (row in rows) {
            val line = LinearLayout(this)
            for (label in row) {
                val button = Button(this).apply {
                    text = label
                    textSize = 12f
                    isAllCaps = false
                    setSingleLine()
                    setPadding(0, 0, 0, 0)
                    setOnClickListener(this@GuideLabelsActivity)
                }
                // A scrolled row can leave only the bottom of a control on screen.
                val cell = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
                if (label.equals("Tile 14") || label.equals("WEEKEND")) {
                    val crop = FrameLayout(this)
                    val params = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    params.topMargin = -(resources.displayMetrics.density * 24).toInt()
                    crop.addView(button, params)
                    line.addView(crop, cell)
                } else line.addView(button, cell)
            }
            grid.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        setContentView(grid)
    }

    override fun onProvideAssistData(data: Bundle?) {
        super.onProvideAssistData(data)
        if (intent.getBooleanExtra("switchOnAssist", false)) {
            intent.removeExtra("switchOnAssist")
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    override fun onClick(view: View?) {
        if (view is Button) view.text = "Activated"
    }
}
