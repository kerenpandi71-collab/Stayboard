package com.stayboard

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var root: LinearLayout

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(28), px(20), px(40))
        }
        val scroll = ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        }
        setContentView(scroll)

        root.addView(TextView(this).apply {
            text = "Stayboard"
            textSize = 30f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        root.addView(TextView(this).apply {
            text = "Keyboard Android buatan sendiri, terinspirasi Gboard."
            textSize = 15f
            alpha = 0.7f
            setPadding(0, px(4), 0, px(20))
        })
        status = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, px(12))
        }
        root.addView(status)
        root.addView(button("1. Aktifkan Stayboard") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) })
        root.addView(button("2. Pilih Stayboard sebagai keyboard") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })
        root.addView(EditText(this).apply {
            hint = "Coba ketik di sini…"
            minLines = 2
        }, lp(top = 16))

        section("Tampilan")
        val group = RadioGroup(this)
        listOf("Ikuti sistem", "Terang", "Gelap").forEachIndexed { i, label ->
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = label
                isChecked = prefs.theme == i
                setOnClickListener { prefs.theme = i }
            })
        }
        root.addView(group)
        if (Build.VERSION.SDK_INT >= 31) {
            switch("Warna dinamis (Material You)", prefs.dynamicColor) { prefs.dynamicColor = it }
        }
        switch("Batas tombol", prefs.keyBorders) { prefs.keyBorders = it }
        switch("Baris angka", prefs.numberRow) { prefs.numberRow = it }
        val heightLabel = TextView(this).apply {
            text = "Tinggi tombol: ${prefs.keyHeight}%"
            textSize = 15f
            setPadding(0, px(12), 0, 0)
        }
        root.addView(heightLabel)
        root.addView(SeekBar(this).apply {
            max = 50
            progress = prefs.keyHeight - 80
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    prefs.keyHeight = value + 80
                    heightLabel.text = "Tinggi tombol: ${prefs.keyHeight}%"
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        section("Mengetik")
        switch("Saran kata", prefs.suggestions) { prefs.suggestions = it }
        switch("Koreksi otomatis", prefs.autocorrect) { prefs.autocorrect = it }
        switch("Prediksi kata berikutnya", prefs.nextWord) { prefs.nextWord = it }
        switch("Ketik dengan geser (gesture)", prefs.gesture) { prefs.gesture = it }
        switch("Kapitalisasi otomatis", prefs.autoCap) { prefs.autoCap = it }
        switch("Spasi dua kali jadi titik", prefs.doubleSpacePeriod) { prefs.doubleSpacePeriod = it }
        switch("Getar saat tombol ditekan", prefs.haptic) { prefs.haptic = it }
        switch("Suara saat tombol ditekan", prefs.sound) { prefs.sound = it }
        root.addView(button("Hapus kata yang dipelajari") {
            UserDict.deleteAll(this)
            prefs.userDictResetAt = System.currentTimeMillis()
            Toast.makeText(this, "Kata yang dipelajari sudah dihapus", Toast.LENGTH_SHORT).show()
        }, lp(top = 16))
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refreshStatus()
    }

    private fun refreshStatus() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        status.text = when {
            current.startsWith("$packageName/") -> "✅ Stayboard aktif dan sedang dipakai"
            enabled -> "⚠️ Stayboard sudah aktif, tinggal dipilih sebagai keyboard"
            else -> "Stayboard belum aktif"
        }
    }

    private fun lp(top: Int = 8) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = px(top) }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun section(title: String) {
        root.addView(TextView(this).apply {
            text = title
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, px(28), 0, px(4))
        })
    }

    @Suppress("DEPRECATION")
    private fun switch(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
        root.addView(Switch(this).apply {
            text = label
            textSize = 15f
            isChecked = value
            setPadding(0, px(10), 0, px(10))
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }, lp(top = 0))
    }
}
