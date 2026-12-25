package local.etikett

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.BLUETOOTH_SCAN
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import org.json.JSONArray
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var printer: Printer
    private val prefs by lazy { getSharedPreferences("etikett", MODE_PRIVATE) }

    private val text by lazy { findViewById<EditText>(R.id.text) }
    private val bold by lazy { findViewById<CheckBox>(R.id.bold) }
    private val singleLine by lazy { findViewById<CheckBox>(R.id.singleLine) }
    private val status by lazy { findViewById<TextView>(R.id.status) }
    private val printButton by lazy { findViewById<Button>(R.id.print) }

    private var lengthMm = 30
    private var copies = 1
    private var busy = false
    private var visible = false
    private var label: Bitmap? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.main)
        printer = Printer(applicationContext)
        window.setDecorFitsSystemWindows(false)
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout()
            )
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsets.CONSUMED
        }

        lengthMm = prefs.getInt("length", 30)
        copies = state?.getInt("copies") ?: 1
        buildSizes()
        bold.isChecked = prefs.getBoolean("bold", true)
        bold.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean("bold", on).apply()
            refresh()
        }
        singleLine.isChecked = prefs.getBoolean("singleLine", false)
        singleLine.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean("singleLine", on).apply()
            refresh()
        }
        text.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable) { refresh() }
            override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
        })
        findViewById<View>(R.id.minus).setOnClickListener { setCopies(copies - 1) }
        findViewById<View>(R.id.plus).setOnClickListener { setCopies(copies + 1) }
        printButton.setOnClickListener { print() }
        setCopies(copies)
        showRecent()
        text.requestFocus()
    }

    override fun onPostCreate(state: Bundle?) {
        super.onPostCreate(state)
        refresh() // after the text field was restored
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("copies", copies)
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        super.onStop()
        visible = false
        if (!busy) printer.close() // free the printer for other devices
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.execute { printer.close() }
        worker.shutdown()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildSizes() {
        val group = findViewById<RadioGroup>(R.id.sizes)
        for (mm in listOf(30, 40, 50)) {
            val button = RadioButton(this).apply {
                id = mm
                text = getString(R.string.length_mm, mm)
                contentDescription = getString(R.string.length_description, mm)
                buttonDrawable = null
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.choice)
                setTextColor(getColorStateList(R.color.choice_text))
                textSize = 16f
            }
            group.addView(button, RadioGroup.LayoutParams(0, RadioGroup.LayoutParams.MATCH_PARENT, 1f)
                .apply { marginEnd = dp(8) })
        }
        group.check(lengthMm)
        group.setOnCheckedChangeListener { _, id ->
            lengthMm = id
            prefs.edit().putInt("length", id).apply()
            refresh()
        }
    }

    private fun setCopies(n: Int) {
        copies = n.coerceIn(1, 20)
        findViewById<TextView>(R.id.copies).text = "$copies×"
    }

    private fun refresh() {
        val input = text.text.toString()
        label = Label.render(input, lengthMm, bold.isChecked, singleLine.isChecked)
        label?.let { findViewById<LabelView>(R.id.preview).bitmap = it }
        if (!busy) {
            if (label == null) show(
                if (singleLine.isChecked) getString(R.string.too_long_line) else getString(R.string.too_long),
                error = true,
            ) else show(null)
        }
        updateButton()
    }

    private fun updateButton() {
        val ready = !busy && label != null && text.text.isNotBlank()
        printButton.isEnabled = ready
        printButton.alpha = if (ready) 1f else 0.4f
    }

    private fun show(message: String?, error: Boolean = false) {
        status.text = message
        status.visibility = if (message == null) View.GONE else View.VISIBLE
        status.setTextColor(getColor(if (error) R.color.error else R.color.ink))
    }

    @SuppressLint("MissingPermission")
    private fun print() {
        val bitmap = label ?: return
        val needed = arrayOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT)
        if (needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestPermissions(needed, 1)
            return
        }
        if (getSystemService(BluetoothManager::class.java).adapter?.isEnabled != true) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 1)
            return
        }

        val printed = text.text.toString().trim()
        val count = copies
        setBusy(true)
        worker.execute {
            val failure = try {
                printer.print(Label.toRaster(bitmap), count) { text, args ->
                    runOnUiThread { show(getString(text, *args)) }
                }
                null
            } catch (e: PrinterException) {
                getString(e.text, *e.args)
            } catch (e: Exception) {
                getString(R.string.print_failed, e.message ?: e.javaClass.simpleName)
            }
            runOnUiThread {
                setBusy(false)
                if (!visible) printer.close()
                if (failure == null) {
                    remember(printed)
                    setCopies(1)
                    show(getString(R.string.printed))
                    text.selectAll() // typing now starts the next label
                } else show(failure, error = true)
            }
        }
    }

    private fun setBusy(on: Boolean) {
        busy = on
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(flag) else window.clearFlags(flag)
        updateButton()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        if (results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) print()
        else show(getString(R.string.permission_needed), error = true)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (result == RESULT_OK) print() else show(getString(R.string.bluetooth_off), error = true)
    }

    private fun recent(): List<String> {
        val json = JSONArray(prefs.getString("recent", "[]"))
        return List(json.length()) { json.getString(it) }
    }

    private fun remember(entry: String) {
        val list = (listOf(entry) + recent().filter { it != entry }).take(15)
        prefs.edit().putString("recent", JSONArray(list).toString()).apply()
        showRecent()
    }

    private fun showRecent() {
        val list = recent()
        findViewById<View>(R.id.recentTitle).visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        val box = findViewById<LinearLayout>(R.id.recent)
        box.removeAllViews()
        for (entry in list) {
            val row = TextView(this).apply {
                text = entry.replace('\n', ' ')
                textSize = 17f
                setTextColor(getColor(R.color.ink))
                setBackgroundResource(R.drawable.surface)
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(14), 0, dp(14), 0)
                setOnClickListener {
                    val field = this@MainActivity.text
                    field.setText(entry)
                    field.setSelection(field.length())
                }
            }
            box.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
                .apply { topMargin = dp(8) })
        }
    }
}
