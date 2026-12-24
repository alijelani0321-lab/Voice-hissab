package com.example.voicecalculator

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sqrt

data class OrderItem(
    val name: String,
    val quantity: Double,
    val unitPrice: Double
) {
    val total: Double get() = quantity * unitPrice
}

sealed class ParseResult {
    data class OrderAdded(val items: List<OrderItem>) : ParseResult()
    data class Calculation(
        val title: String,
        val expression: String,
        val answerText: String,
        val numericAnswer: Double
    ) : ParseResult()
    data class Command(val action: String) : ParseResult()
    data class Error(val message: String) : ParseResult()
}

class VoiceParserEngine(private val dbHelper: LocalDatabaseHelper) {

    private val baseDictionary = mapOf(
        // Operators
        "plus" to "+", "add" to "+", "jama" to "+", "jod" to "+", "جمع" to "+", "زائد" to "+",
        "minus" to "-", "subtract" to "-", "kam" to "-", "ghatao" to "-", "منفی" to "-", "ناقص" to "-",
        "multiply" to "*", "times" to "*", "into" to "*", "zarb" to "*", "guna" to "*", "ضرب" to "*",
        "divide" to "/", "by" to "/", "taqseem" to "/", "bhaag" to "/", "تقسیم" to "/",
        "percent" to "%", "percentage" to "%", "feesad" to "%", "فیصد" to "%", "بالمئة" to "%",
        "power" to "^", "square" to "^2", "cube" to "^3", "root" to "sqrt", "underroot" to "sqrt",

        // Numbers (Multi-language)
        "zero" to "0", "sifar" to "0", "صفر" to "0",
        "one" to "1", "ek" to "1", "aik" to "1", "ایک" to "1", "wahid" to "1",
        "two" to "2", "do" to "2", "دو" to "2", "ithnan" to "2",
        "three" to "3", "teen" to "3", "تین" to "3", "thalatha" to "3",
        "four" to "4", "char" to "4", "chaar" to "4", "چار" to "4", "arbaa" to "4",
        "five" to "5", "paanch" to "5", "panch" to "5", "پانچ" to "5", "khamsa" to "5",
        "six" to "6", "che" to "6", "chhe" to "6", "چھ" to "6", "sitta" to "6",
        "seven" to "7", "saat" to "7", "سات" to "7", "saba" to "7",
        "eight" to "8", "aath" to "8", "آٹھ" to "8", "thamaniya" to "8",
        "nine" to "9", "nau" to "9", "نو" to "9", "tisa" to "9",
        "ten" to "10", "das" to "10", "دس" to "10", "ashara" to "10",
        "eleven" to "11", "gyarah" to "11", "گیارہ" to "11",
        "twelve" to "12", "barah" to "12", "بارہ" to "12",
        "fifteen" to "15", "pandrah" to "15", "پندرہ" to "15",
        "twenty" to "20", "bees" to "20", "بیس" to "20",
        "thirty" to "30", "tees" to "30", "تیس" to "30",
        "forty" to "40", "chalis" to "40", "چالیس" to "40",
        "fifty" to "50", "pachas" to "50", "pachaas" to "50", "پچاس" to "50",
        "sixty" to "60", "saath" to "60", "ساٹھ" to "60",
        "seventy" to "70", "sattar" to "70", "ستر" to "70",
        "eighty" to "80", "assi" to "80", "اسی" to "80",
        "ninety" to "90", "navve" to "90", "nabbe" to "90", "نوے" to "90",
        "hundred" to "100", "sau" to "100", "so" to "100", "سو" to "100",
        "thousand" to "1000", "hazar" to "1000", "hazaar" to "1000", "ہزار" to "1000",
        "lakh" to "100000", "لاکھ" to "100000",

        // Quantity / Unit Helpers
        "darjan" to "*12", "dozen" to "*12", "درجن" to "*12",
        "aadha" to "0.5", "half" to "0.5", "آدھا" to "0.5",
        "pao" to "0.25", "quarter" to "0.25", "پاؤ" to "0.25",

        // Noise Words
        "rupay" to "", "rupees" to "", "rs" to "", "riyal" to "", "taka" to "", "روپے" to "",
        "ka" to "", "ki" to "", "ke" to "", "wala" to "", "of" to "*"
    )

    private val clearCommands = setOf("clear", "reset", "saaf", "mita", "صاف", "نیا")
    private val totalCommands = setOf("total", "hisaab", "bill", "kitna", "کل", "حساب", "بل")
    private val saveCommands = setOf("save", "mehfooz", "محفوظ")
    private val undoCommands = setOf("undo", "hatao", "wapas", "ہٹاؤ", "واپس")

    private fun normalizeDigits(input: String): String {
        val sb = StringBuilder()
        for (ch in input) {
            when (ch) {
                in '۰'..'۹' -> sb.append((ch - '۰' + '0'.code).toChar())
                in '٠'..'٩' -> sb.append((ch - '٠' + '0'.code).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun processVoiceInput(rawText: String): ParseResult {
        val customDict = dbHelper.getAllCustomWords()
        val combinedDict = baseDictionary + customDict

        val text = normalizeDigits(rawText.lowercase().trim())
        val rawWords = text.split(Regex("\\s+")).filter { it.isNotEmpty() }

        if (rawWords.size <= 2) {
            if (rawWords.any { it in clearCommands || combinedDict[it] == "CLEAR" }) return ParseResult.Command("CLEAR")
            if (rawWords.any { it in totalCommands || combinedDict[it] == "TOTAL" }) return ParseResult.Command("TOTAL")
            if (rawWords.any { it in saveCommands || combinedDict[it] == "SAVE" }) return ParseResult.Command("SAVE")
            if (rawWords.any { it in undoCommands || combinedDict[it] == "UNDO" }) return ParseResult.Command("UNDO")
        }

        val mappedTokens = rawWords.mapNotNull { w ->
            val mapped = combinedDict[w]
            if (mapped == "") null else (mapped ?: w)
        }

        val finalTokens = combineCompoundNumbers(mappedTokens)
        val normalizedText = finalTokens.joinToString(" ")

        if (text.contains("discount") || text.contains("chhoot") || text.contains("رعایت")) {
            val num = Regex("\\d+(\\.\\d+)?").find(normalizedText)?.value?.toDoubleOrNull()
            if (num != null) return ParseResult.Command("DISCOUNT:$num")
        }
        if (text.contains("gst") || text.contains("tax") || text.contains("ٹیکس")) {
            val num = Regex("\\d+(\\.\\d+)?").find(normalizedText)?.value?.toDoubleOrNull()
            if (num != null) return ParseResult.Command("TAX:$num")
        }

        checkBuiltInFormulas(normalizedText)?.let { return it }

        val hasMathOperator = finalTokens.any {
            it in listOf("+", "-", "*", "/", "^", "sqrt") ||
                it.startsWith("^") || it.startsWith("*") || it.startsWith("/")
        }
        val orderItems = extractOrderItems(normalizedText)
        if (!hasMathOperator && orderItems.isNotEmpty()) {
            return ParseResult.OrderAdded(orderItems)
        }

        return try {
            val cleanExpr = buildMathExpression(normalizedText)
            if (cleanExpr.isEmpty()) return ParseResult.Error("Samajh nahi aaya: \"$rawText\"")
            val result = evaluateExpression(cleanExpr)
            val rounded = round2(result)
            ParseResult.Calculation("Calculator", cleanExpr, "$rounded", rounded)
        } catch (e: Exception) {
            ParseResult.Error("Samajh nahi aaya: \"$rawText\"")
        }
    }

    private fun checkBuiltInFormulas(text: String): ParseResult? {
        val nums = Regex("\\d+(\\.\\d+)?").findAll(text).map { it.value.toDouble() }.toList()

        if ((text.contains("profit") || text.contains("munafa") || text.contains("منافع")) && nums.size >= 2) {
            val cost = nums[0]
            val sell = nums[1]
            val profit = sell - cost
            val profitPct = if (cost != 0.0) (profit / cost) * 100.0 else 0.0
            val marginPct = if (sell != 0.0) (profit / sell) * 100.0 else 0.0
            return ParseResult.Calculation(
                "Profit & Margin",
                "Cost: $cost, Sell: $sell",
                "Profit: ${round2(profit)} (${round2(profitPct)}%)\nMargin: ${round2(marginPct)}%",
                round2(profit)
            )
        }

        if ((text.contains("average") || text.contains("ausat") || text.contains("اوسط")) && nums.isNotEmpty()) {
            val avg = nums.sum() / nums.size
            return ParseResult.Calculation("Average (Ausat)", nums.joinToString(", "), "Average: ${round2(avg)}", round2(avg))
        }

        if ((text.contains("circle") || text.contains("daira") || text.contains("دائرہ")) && nums.isNotEmpty()) {
            val r = nums[0]
            val area = PI * r * r
            return ParseResult.Calculation("Circle Area (πr²)", "Radius = $r", "Area: ${round2(area)}", round2(area))
        }

        if ((text.contains("area") || text.contains("raqba") || text.contains("رقبہ")) && nums.size >= 2) {
            val area = nums[0] * nums[1]
            return ParseResult.Calculation("Area (L × W)", "${nums[0]} × ${nums[1]}", "Area: ${round2(area)}", round2(area))
        }

        if ((text.contains("interest") || text.contains("sood") || text.contains("سود")) && nums.size >= 3) {
            val p = nums[0]
            val r = nums[1]
            val t = nums[2]
            val interest = (p * r * t) / 100.0
            val total = p + interest
            return ParseResult.Calculation(
                "Simple Interest",
                "P=$p, R=$r%, T=${t}yr",
                "Interest: ${round2(interest)}\nTotal: ${round2(total)}",
                round2(total)
            )
        }

        if (text.contains("emi") && nums.size >= 3) {
            val p = nums[0]
            val monthlyRate = (nums[1] / 12.0) / 100.0
            val n = nums[2]
            val emi = if (monthlyRate == 0.0) p / n else {
                val factor = (1 + monthlyRate).pow(n)
                (p * monthlyRate * factor) / (factor - 1)
            }
            return ParseResult.Calculation(
                "Monthly EMI",
                "Loan=$p, Rate=${nums[1]}%, Months=${n.toInt()}",
                "EMI: ${round2(emi)} / month",
                round2(emi)
            )
        }

        if ((text.contains("rate") || text.contains("per piece") || text.contains("fi adad")) && nums.size >= 2 && nums[1] != 0.0) {
            val perUnit = nums[0] / nums[1]
            return ParseResult.Calculation("Per Unit Rate", "${nums[0]} ÷ ${nums[1]}", "1 Piece = ${round2(perUnit)}", round2(perUnit))
        }

        return null
    }

    private fun combineCompoundNumbers(tokens: List<String>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < tokens.size) {
            val num = tokens[i].toDoubleOrNull()
            if (num != null && i + 1 < tokens.size) {
                val next = tokens[i + 1].toDoubleOrNull()
                if (next != null) {
                    val isScaleSequence = (next == 100.0 || next == 1000.0 || next == 100000.0) ||
                        (num >= 100.0 && next < num) ||
                        (num in listOf(20.0, 30.0, 40.0, 50.0, 60.0, 70.0, 80.0, 90.0) && next in 1.0..9.0)

                    if (isScaleSequence) {
                        var total = 0.0
                        var current = 0.0
                        var j = i
                        while (j < tokens.size) {
                            val v = tokens[j].toDoubleOrNull() ?: break
                            if (v == 1000.0 || v == 100000.0) {
                                current = (if (current == 0.0) 1.0 else current) * v
                                total += current
                                current = 0.0
                            } else if (v == 100.0) {
                                current = (if (current == 0.0) 1.0 else current) * 100.0
                            } else {
                                if (current > 0.0 && current < 20.0 && v < 100.0) break
                                current += v
                            }
                            j++
                        }
                        val combined = total + current
                        out.add(if (combined % 1.0 == 0.0) combined.toLong().toString() else combined.toString())
                        i = j
                        continue
                    }
                }
            }
            out.add(tokens[i])
            i++
        }
        return out
    }

    private fun extractOrderItems(normalizedText: String): List<OrderItem> {
        val items = mutableListOf<OrderItem>()
        val segments = normalizedText.split(Regex("\\b(aur|and|اور|و)\\b|,"))

        for (seg in segments) {
            val s = seg.trim()
            if (s.isEmpty()) continue

            val matchQtyFirst = Regex("^(\\d+(?:\\.\\d+)?)\\s+([\\p{L}]+(?:\\s+[\\p{L}]+)?)\\s+(\\d+(?:\\.\\d+)?)$").find(s)
            if (matchQtyFirst != null) {
                items.add(
                    OrderItem(
                        name = matchQtyFirst.groupValues[2].replaceFirstChar { it.uppercase() },
                        quantity = matchQtyFirst.groupValues[1].toDouble(),
                        unitPrice = matchQtyFirst.groupValues[3].toDouble()
                    )
                )
                continue
            }

            val matchNameFirst = Regex("^([\\p{L}]+(?:\\s+[\\p{L}]+)?)\\s+(\\d+(?:\\.\\d+)?)$").find(s)
            if (matchNameFirst != null) {
                items.add(
                    OrderItem(
                        name = matchNameFirst.groupValues[1].replaceFirstChar { it.uppercase() },
                        quantity = 1.0,
                        unitPrice = matchNameFirst.groupValues[2].toDouble()
                    )
                )
            }
        }
        return items
    }

    private fun buildMathExpression(text: String): String {
        var expr = text.replace(Regex("[^0-9.+\\-*/^()%sqrt]"), " ")
            .replace(Regex("\\s+"), "")

        val pctPattern = Regex("(\\d+(?:\\.\\d+)?)([+-])(\\d+(?:\\.\\d+)?)%")
        while (pctPattern.containsMatchIn(expr)) {
            expr = pctPattern.replace(expr) { m ->
                "(${m.groupValues[1]}${m.groupValues[2]}(${m.groupValues[1]}*${m.groupValues[3]}/100))"
            }
        }
        expr = expr.replace(Regex("(\\d+(?:\\.\\d+)?)%"), "($1/100)")
        return expr
    }

    private fun evaluateExpression(str: String): Double {
        return object : Any() {
            var pos = -1
            var ch = 0

            fun nextChar() { ch = if (++pos < str.length) str[pos].code else -1 }
            fun eat(charToEat: Int): Boolean {
                while (ch == ' '.code) nextChar()
                if (ch == charToEat) { nextChar(); return true }
                return false
            }

            fun parse(): Double {
                nextChar()
                val x = parseExpression()
                if (pos < str.length) throw RuntimeException("Unexpected char")
                return x
            }

            fun parseExpression(): Double {
                var x = parseTerm()
                while (true) {
                    if (eat('+'.code)) x += parseTerm()
                    else if (eat('-'.code)) x -= parseTerm()
                    else return x
                }
            }

            fun parseTerm(): Double {
                var x = parseFactor()
                while (true) {
                    if (eat('*'.code)) x *= parseFactor()
                    else if (eat('/'.code)) x /= parseFactor()
                    else return x
                }
            }

            fun parseFactor(): Double {
                if (eat('+'.code)) return parseFactor()
                if (eat('-'.code)) return -parseFactor()
                var x: Double
                val startPos = pos
                if (eat('('.code)) {
                    x = parseExpression()
                    eat(')'.code)
                } else if (ch in '0'.code..'9'.code || ch == '.'.code) {
                    while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
                    x = str.substring(startPos, pos).toDouble()
                } else if (ch in 'a'.code..'z'.code) {
                    while (ch in 'a'.code..'z'.code) nextChar()
                    val func = str.substring(startPos, pos)
                    x = parseFactor()
                    x = if (func == "sqrt") sqrt(x) else throw RuntimeException("Unknown func: $func")
                } else {
                    throw RuntimeException("Unexpected char")
                }
                if (eat('^'.code)) x = x.pow(parseFactor())
                return x
            }
        }.parse()
    }

    private fun round2(v: Double): Double = Math.round(v * 100.0) / 100.0
}
