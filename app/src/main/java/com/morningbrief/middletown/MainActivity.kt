package com.morningbrief.middletown

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val ink = Color.parseColor("#1A1917")
        val muted = Color.parseColor("#5C574E")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F8F4EA"))
            setPadding(48, 72, 48, 48)
        }

        val title = TextView(this).apply {
            text = "The Daily Brief"
            textSize = 28f
            typeface = Typeface.create("serif", Typeface.BOLD)
            setTextColor(ink)
        }

        val subtitle = TextView(this).apply {
            text = "Standalone widget companion — your local weather, calendar, and the day's phrases, wherever you are.\n\n" +
                "Weather follows this phone's location. If you skip location, the widget falls back to Middletown, Ohio.\n\n" +
                "Long-press your Galaxy S24 Ultra home screen → Widgets → The Daily Brief to add the Large (4×4) or Medium widget."
            textSize = 15f
            setTextColor(muted)
            setPadding(0, 24, 0, 32)
        }

        val btnCal = Button(this).apply {
            text = "Grant Calendar Permission"
            setOnClickListener {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_CALENDAR)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    ActivityCompat.requestPermissions(
                        this@MainActivity,
                        arrayOf(Manifest.permission.READ_CALENDAR),
                        101
                    )
                } else {
                    MorningBriefLargeWidget.updateAll(this@MainActivity)
                    MorningBriefMediumWidget.updateAll(this@MainActivity)
                }
            }
        }

        val btnLoc = Button(this).apply {
            text = "Use My Location for Weather"
            setOnClickListener {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    ActivityCompat.requestPermissions(
                        this@MainActivity,
                        arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION),
                        102
                    )
                } else {
                    MorningBriefLargeWidget.updateAll(this@MainActivity)
                    MorningBriefMediumWidget.updateAll(this@MainActivity)
                }
            }
        }

        val btnRefresh = Button(this).apply {
            text = "Refresh Widgets Now"
            setOnClickListener {
                MorningBriefLargeWidget.updateAll(this@MainActivity)
                MorningBriefMediumWidget.updateAll(this@MainActivity)
            }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(btnCal)
        root.addView(btnLoc)
        root.addView(btnRefresh)
        setContentView(root)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        MorningBriefLargeWidget.updateAll(this)
        MorningBriefMediumWidget.updateAll(this)
    }
}
