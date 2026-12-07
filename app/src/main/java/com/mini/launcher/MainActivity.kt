package com.mini.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val gridView = GridView(this).apply {
            numColumns = 4
            verticalSpacing = 32
            horizontalSpacing = 16
            setPadding(24, 64, 24, 24)
        }
        setContentView(gridView)

        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val apps = pm.queryIntentActivities(mainIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        gridView.adapter = object : BaseAdapter() {
            override fun getCount(): Int = apps.size
            override fun getItem(position: Int): Any = apps[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val info = apps[position]
                val box = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(8, 8, 8, 8)
                }

                val icon = ImageView(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(120, 120)
                    setImageDrawable(info.loadIcon(pm))
                }

                val label = TextView(this@MainActivity).apply {
                    text = info.loadLabel(pm)
                    textSize = 12f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    setTextColor(0xFFFFFFFF.toInt())
                    setShadowLayer(4f, 1f, 1f, 0xFF000000.toInt())
                }

                box.addView(icon)
                box.addView(label)
                return box
            }
        }

        gridView.setOnItemClickListener { _, _, position, _ ->
            val pkg = apps[position].activityInfo.packageName
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                startActivity(launchIntent)
            }
        }
    }

    override fun onBackPressed() {
        // Mencegah tombol kembali menutup layar utama
    }
}
