package com.example.voicecalculator

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var dbHelper: LocalDatabaseHelper
    private lateinit var parserEngine: VoiceParserEngine
    private lateinit var speechRecognizer: SpeechRecognizer
    private lateinit var tts: TextToSpeech
    private lateinit var orderAdapter: OrderAdapter

    private val currentOrders = mutableListOf<OrderItem>()
    private var discountPercent = 0.0
    private var taxPercent = 0.0

    private val languages = listOf(
        "Urdu (Pakistan)" to "ur-PK",
        "Hindi (India)" to "hi-IN",
        "English (US)" to "en-US",
        "Arabic (Saudi)" to "ar-SA",
        "Punjabi (India)" to "pa-IN",
        "Bengali" to "bn-BD",
        "Tamil" to "ta-IN"
    )
    private var selectedLocale = "ur-PK"

    private lateinit var tvSpoken: TextView
    private lateinit var tvFormulaResult: TextView
    private lateinit var tvBillSummary: TextView
    private lateinit var btnMic: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dbHelper = LocalDatabaseHelper(this)
        parserEngine = VoiceParserEngine(dbHelper)
        tts = TextToSpeech(this, this)

        tvSpoken = findViewById(R.id.tvSpoken)
        tvFormulaResult = findViewById(R.id.tvFormulaResult)
        tvBillSummary = findViewById(R.id.tvBillSummary)
        btnMic = findViewById(R.id.btnMic)

        val rvOrders: RecyclerView = findViewById(R.id.rvOrders)
        orderAdapter = OrderAdapter(currentOrders) { index ->
            currentOrders.removeAt(index)
            orderAdapter.notifyItemRemoved(index)
            updateBillSummary(speak = false)
        }
        rvOrders.layoutManager = LinearLayoutManager(this)
        rvOrders.adapter = orderAdapter

        val spinner: Spinner = findViewById(R.id.spinnerLanguage)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            languages.map { it.first }
        )
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p3: Long) {
                selectedLocale = languages[pos].second
                if (::tts.isInitialized) {
                    tts.language = Locale.forLanguageTag(selectedLocale)
                }
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        findViewById<Button>(R.id.btnClear).setOnClickListener { clearBill() }
        findViewById<Button>(R.id.btnSaveBill).setOnClickListener { saveCurrentBill() }
        findViewById<Button>(R.id.btnCustomWord).setOnClickListener { showAddCustomWordDialog() }
        findViewById<Button>(R.id.btnHistory).setOnClickListener { showHistoryDialog() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }

        setupSpeechRecognizer()
        btnMic.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            } else {
                startListening()
            }
        }
    }

    private fun setupSpeechRecognizer() {
        speechRecognizer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        ) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        } else {
            SpeechRecognizer.createSpeechRecognizer(this)
        }

        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { tvSpoken.text = "Sun raha hoon..." }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { tvSpoken.text = "Hisaab lagaya ja raha hai..." }
            override fun onError(error: Int) { tvSpoken.text = "Dobara bolein (Error: $error)" }

            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull() ?: return
                tvSpoken.text = "Aapne kaha: \"$spoken\""
                handleVoiceCommand(spoken)
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLocale)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        speechRecognizer.startListening(intent)
    }

    private fun handleVoiceCommand(spoken: String) {
        when (val result = parserEngine.processVoiceInput(spoken)) {
            is ParseResult.OrderAdded -> {
                val startPos = currentOrders.size
                currentOrders.addAll(result.items)
                orderAdapter.notifyItemRangeInserted(startPos, result.items.size)
                tvFormulaResult.text = "+${result.items.size} Item(s) Added"
                updateBillSummary(speak = true)
            }
            is ParseResult.Calculation -> {
                tvFormulaResult.text = "${result.title}\n${result.answerText}"
                speakOut("${result.numericAnswer}")
            }
            is ParseResult.Command -> {
                when {
                    result.action == "CLEAR" -> clearBill()
                    result.action == "TOTAL" -> updateBillSummary(speak = true)
                    result.action == "SAVE" -> saveCurrentBill()
                    result.action == "UNDO" && currentOrders.isNotEmpty() -> {
                        val last = currentOrders.size - 1
                        currentOrders.removeAt(last)
                        orderAdapter.notifyItemRemoved(last)
                        updateBillSummary(speak = true)
                    }
                    result.action.startsWith("DISCOUNT:") -> {
                        discountPercent = result.action.substringAfter(":").toDouble()
                        updateBillSummary(speak = true)
                    }
                    result.action.startsWith("TAX:") -> {
                        taxPercent = result.action.substringAfter(":").toDouble()
                        updateBillSummary(speak = true)
                    }
                }
            }
            is ParseResult.Error -> {
                tvFormulaResult.text = result.message
            }
        }
    }

    private fun calculateGrandTotal(): Double {
        val sub = currentOrders.sumOf { it.total }
        val afterDisc = sub - (sub * discountPercent / 100.0)
        return afterDisc + (afterDisc * taxPercent / 100.0)
    }

    private fun updateBillSummary(speak: Boolean) {
        val sub = currentOrders.sumOf { it.total }
        val grand = calculateGrandTotal()
        val text = StringBuilder("SubTotal: $sub")
        if (discountPercent > 0) text.append(" | Disc: -$discountPercent%")
        if (taxPercent > 0) text.append(" | Tax: +$taxPercent%")
        text.append("\nGrand Total: $grand")
        tvBillSummary.text = text.toString()

        if (speak) speakOut("Total $grand")
    }

    private fun clearBill() {
        currentOrders.clear()
        orderAdapter.notifyDataSetChanged()
        discountPercent = 0.0
        taxPercent = 0.0
        tvFormulaResult.text = "0"
        updateBillSummary(speak = false)
        speakOut("Clear")
    }

    private fun saveCurrentBill() {
        if (currentOrders.isEmpty()) {
            Toast.makeText(this, "Bill khali hai!", Toast.LENGTH_SHORT).show()
            return
        }
        val summary = currentOrders.joinToString(", ") { "${it.quantity} ${it.name} (${it.total})" }
        val grand = calculateGrandTotal()
        dbHelper.saveBill(summary, grand)
        Toast.makeText(this, "Bill phone mein save ho gaya!", Toast.LENGTH_SHORT).show()
        speakOut("Bill saved")
    }

    private fun showAddCustomWordDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 10)
        }
        val etWord = EditText(this).apply { hint = "Bolne wala lafz (e.g. peti, jodo, riyal)" }
        val etToken = EditText(this).apply { hint = "Matlab/Symbol (e.g. *24, +, *, 100, CLEAR)" }
        layout.addView(etWord)
        layout.addView(etToken)

        AlertDialog.Builder(this)
            .setTitle("Apni Language ka Lafz Add Karein")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val w = etWord.text.toString().trim()
                val t = etToken.text.toString().trim()
                if (w.isNotEmpty()) {
                    dbHelper.addCustomWord(w, t)
                    Toast.makeText(this, "\"$w\" save ho gaya!", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showHistoryDialog() {
        val history = dbHelper.getBillHistory()
        val msg = if (history.isEmpty()) {
            "Abhi koi bill save nahi hai."
        } else {
            history.joinToString("\n\n") { "📅 ${it.date}\n${it.summary}\nTotal: ${it.grandTotal}" }
        }
        AlertDialog.Builder(this)
            .setTitle("Saved Bills History")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun speakOut(text: String) {
        if (::tts.isInitialized) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.forLanguageTag(selectedLocale)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::speechRecognizer.isInitialized) speechRecognizer.destroy()
        if (::tts.isInitialized) tts.shutdown()
    }
}
