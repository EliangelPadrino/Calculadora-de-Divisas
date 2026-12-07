package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

class CalculatorViewModel(application: Application, private val repository: CurrencyRepository) : AndroidViewModel(application) {

    // Exchange rates in memory (state flow)
    private val _usdToVes = MutableStateFlow(repository.defaultUsdToVes)
    val usdToVes: StateFlow<Double> = _usdToVes.asStateFlow()

    private val _eurToVes = MutableStateFlow(repository.defaultEurToVes)
    val eurToVes: StateFlow<Double> = _eurToVes.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    // Default currency applied to newly typed number tokens
    val defaultInputCurrency = MutableStateFlow(CurrencyType.USD)

    // Current output/display target currency for the final calculator result
    private val _targetResultCurrency = MutableStateFlow(CurrencyType.VES)
    val targetResultCurrency: StateFlow<CurrencyType> = _targetResultCurrency.asStateFlow()

    // Active typed tokens in the current formula
    private val _activeTokens = MutableStateFlow<List<CalcToken>>(emptyList())
    val activeTokens: StateFlow<List<CalcToken>> = _activeTokens.asStateFlow()

    // Instant calculated result always maintained in Bolívares (VES)
    private val _instantResultVes = MutableStateFlow(0.0)
    val instantResultVes: StateFlow<Double> = _instantResultVes.asStateFlow()

    // Taped and long-pressed token tracking states
    private val _activeTapTokenId = MutableStateFlow<String?>(null)
    val activeTapTokenId: StateFlow<String?> = _activeTapTokenId.asStateFlow()

    private val _activeLongPressTokenId = MutableStateFlow<String?>(null)
    val activeLongPressTokenId: StateFlow<String?> = _activeLongPressTokenId.asStateFlow()

    // Font size scaling state for reduced sight users
    private val _fontScale = MutableStateFlow(1.0f)
    val fontScale: StateFlow<Float> = _fontScale.asStateFlow()

    // Dark / Light theme state
    private val _isDarkTheme = MutableStateFlow(false)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    // Scientific calculator mode & angle unit (DEG = true, RAD = false)
    private val _isScientificMode = MutableStateFlow(false)
    val isScientificMode: StateFlow<Boolean> = _isScientificMode.asStateFlow()

    private val _isDegreeMode = MutableStateFlow(true)
    val isDegreeMode: StateFlow<Boolean> = _isDegreeMode.asStateFlow()

    // True when the active expression uses scientific functions, powers, or constants
    private val _isScientificExpression = MutableStateFlow(false)
    val isScientificExpression: StateFlow<Boolean> = _isScientificExpression.asStateFlow()

    // Raw mathematical result for scientific expressions (Double.NaN represents math error)
    private val _scientificResult = MutableStateFlow(0.0)
    val scientificResult: StateFlow<Double> = _scientificResult.asStateFlow()

    fun toggleScientificMode(enabled: Boolean = !_isScientificMode.value) {
        _isScientificMode.value = enabled
    }

    fun toggleAngleMode() {
        _isDegreeMode.value = !_isDegreeMode.value
        recalculateInstantResult()
    }

    fun toggleDarkTheme(enabled: Boolean = !_isDarkTheme.value) {
        _isDarkTheme.value = enabled
    }

    fun increaseFontScale() {
        if (_fontScale.value < 1.6f) {
            _fontScale.value = (_fontScale.value + 0.15f).coerceAtMost(1.6f)
        }
    }

    fun decreaseFontScale() {
        if (_fontScale.value > 0.7f) {
            _fontScale.value = (_fontScale.value - 0.15f).coerceAtLeast(0.7f)
        }
    }

    // Database conversion history
    val history: StateFlow<List<HistoryEntity>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Alerts Configuration (configurable by user, optional)
    private val _alertsEnabled = MutableStateFlow(true)
    val alertsEnabled: StateFlow<Boolean> = _alertsEnabled.asStateFlow()

    private val _usdUpperThreshold = MutableStateFlow(41.0)
    val usdUpperThreshold: StateFlow<Double> = _usdUpperThreshold.asStateFlow()

    private val _usdLowerThreshold = MutableStateFlow(39.0)
    val usdLowerThreshold: StateFlow<Double> = _usdLowerThreshold.asStateFlow()

    private val _eurUpperThreshold = MutableStateFlow(44.0)
    val eurUpperThreshold: StateFlow<Double> = _eurUpperThreshold.asStateFlow()

    private val _eurLowerThreshold = MutableStateFlow(42.0)
    val eurLowerThreshold: StateFlow<Double> = _eurLowerThreshold.asStateFlow()

    // Active visual notification message inside the app
    private val _activeNotification = MutableStateFlow<String?>(null)
    val activeNotification: StateFlow<String?> = _activeNotification.asStateFlow()

    // Simulated Offline Mode State (allows user to test offline response dynamically!)
    private val _isOfflineSimulated = MutableStateFlow(false)
    val isOfflineSimulated: StateFlow<Boolean> = _isOfflineSimulated.asStateFlow()

    // Timestamp tracking for of last rates synced/cached
    private val _lastSyncTimestamp = MutableStateFlow(System.currentTimeMillis())
    val lastSyncTimestamp: StateFlow<Long> = _lastSyncTimestamp.asStateFlow()

    init {
        // Collect database-cached rates first, then request network sync
        viewModelScope.launch {
            repository.cachedRatesFlow.collect { cached ->
                cached?.let {
                    _usdToVes.value = it.usdToVes
                    _eurToVes.value = it.eurToVes
                    _lastSyncTimestamp.value = it.timestamp
                }
            }
        }
        syncRates()
    }

    fun syncRates() {
        viewModelScope.launch {
            _isSyncing.value = true
            val success = if (_isOfflineSimulated.value) {
                // If offline is simulated, don't ping the live network API
                false
            } else {
                repository.fetchAndCacheLatestRates()
            }
            val finalRates = repository.getExchangeRates()
            _usdToVes.value = finalRates.usdToVes
            _eurToVes.value = finalRates.eurToVes
            _lastSyncTimestamp.value = finalRates.timestamp
            _isSyncing.value = false
            recalculateInstantResult()
            checkAlerts(finalRates.usdToVes, finalRates.eurToVes)
        }
    }

    // Toggle simulated offline connection
    fun toggleOfflineSimulation(enabled: Boolean) {
        _isOfflineSimulated.value = enabled
        syncRates()
    }

    // Toggle alerts overall
    fun toggleAlerts(enabled: Boolean) {
        _alertsEnabled.value = enabled
        if (enabled) {
            checkAlerts(_usdToVes.value, _eurToVes.value)
        } else {
            _activeNotification.value = null
        }
    }

    // Update threshold bounds
    fun updateUsdBounds(upper: Double, lower: Double) {
        _usdUpperThreshold.value = upper
        _usdLowerThreshold.value = lower
        if (_alertsEnabled.value) {
            checkAlerts(_usdToVes.value, _eurToVes.value)
        }
    }

    fun updateEurBounds(upper: Double, lower: Double) {
        _eurUpperThreshold.value = upper
        _eurLowerThreshold.value = lower
        if (_alertsEnabled.value) {
            checkAlerts(_usdToVes.value, _eurToVes.value)
        }
    }

    // Direct triggering / simulation of a rate fluctuation to verify notifications!
    fun simulateRateJump(usd: Double, eur: Double) {
        _usdToVes.value = usd
        _eurToVes.value = eur
        recalculateInstantResult()
        checkAlerts(usd, eur)
    }

    fun dismissNotification() {
        _activeNotification.value = null
    }

    // Rate limit monitoring logic
    private fun checkAlerts(usd: Double, eur: Double) {
        if (!_alertsEnabled.value) return
        val alerts = mutableListOf<String>()

        if (usd > _usdUpperThreshold.value) {
            alerts.add("Dólar supera límite superior de ${_usdUpperThreshold.value} Bs. (Actual: ${formatValue(usd)} Bs.)")
        } else if (usd < _usdLowerThreshold.value) {
            alerts.add("Dólar cae por debajo de ${_usdLowerThreshold.value} Bs. (Actual: ${formatValue(usd)} Bs.)")
        }

        if (eur > _eurUpperThreshold.value) {
            alerts.add("Euro supera límite superior de ${_eurUpperThreshold.value} Bs. (Actual: ${formatValue(eur)} Bs.)")
        } else if (eur < _eurLowerThreshold.value) {
            alerts.add("Euro cae por debajo de ${_eurLowerThreshold.value} Bs. (Actual: ${formatValue(eur)} Bs.)")
        }

        if (alerts.isNotEmpty()) {
            _activeNotification.value = alerts.joinToString("\n\n")
        } else {
            _activeNotification.value = null
        }
    }

    // Date formatting helper for conversion logs
    fun formatTimestamp(timestamp: Long): String {
        if (timestamp == 0L) return "Reciente"
        val sdf = java.text.SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault())
        return sdf.format(java.util.Date(timestamp))
    }

    // Set the specific target display currency (VES, USD, EUR) on click of top buttons
    fun setTargetResultCurrency(currency: CurrencyType) {
        _targetResultCurrency.value = currency
    }

    // Add normal calculator inputs: digits, operators, triggers
    fun onDigitClicked(digit: String) {
        val currentList = _activeTokens.value.toMutableList()
        val defaultCurrency = defaultInputCurrency.value

        if (currentList.isEmpty() || currentList.last() is CalcToken.OperatorToken) {
            val lastOp = (currentList.lastOrNull() as? CalcToken.OperatorToken)?.operator
            if (lastOp == ")" || lastOp in ScientificExpressionEvaluator.SCIENTIFIC_CONSTANTS) {
                // If the user starts typing a digit immediately after ')' or a constant (π, e), append × first
                currentList.add(
                    CalcToken.OperatorToken(
                        id = UUID.randomUUID().toString(),
                        operator = "×"
                    )
                )
            }
            // Start a new number token
            currentList.add(
                CalcToken.NumberToken(
                    id = UUID.randomUUID().toString(),
                    valueString = if (digit == ",") "0," else digit,
                    currency = defaultCurrency
                )
            )
        } else {
            val lastNum = currentList.last() as CalcToken.NumberToken
            val updatedValue = if (digit == "," && lastNum.valueString.contains(",")) {
                lastNum.valueString // disallow multiple decimal separators
            } else {
                lastNum.valueString + digit
            }
            currentList[currentList.size - 1] = lastNum.copy(valueString = updatedValue)
        }
        _activeTokens.value = currentList
        recalculateInstantResult()
        clearInteractivePopups()
    }

    fun onOperatorClicked(op: String) {
        val currentList = _activeTokens.value.toMutableList()
        if (currentList.isEmpty()) {
            // Allow leading unary minus for negative numbers/expressions
            if (op == "-") {
                currentList.add(
                    CalcToken.OperatorToken(
                        id = UUID.randomUUID().toString(),
                        operator = "-"
                    )
                )
                _activeTokens.value = currentList
                recalculateInstantResult()
                clearInteractivePopups()
            }
            return
        }

        if (currentList.last() is CalcToken.OperatorToken) {
            val lastOp = (currentList.last() as CalcToken.OperatorToken).operator
            if (lastOp == "(" && op == "-") {
                // Allow negative values right after opening parenthesis, e.g. sin(-30) or (-5)
                currentList.add(
                    CalcToken.OperatorToken(
                        id = UUID.randomUUID().toString(),
                        operator = op
                    )
                )
            } else if (lastOp == ")" || lastOp in ScientificExpressionEvaluator.SCIENTIFIC_CONSTANTS) {
                // Append after closing parenthesis or scientific constant (π, e)
                currentList.add(
                    CalcToken.OperatorToken(
                        id = UUID.randomUUID().toString(),
                        operator = op
                    )
                )
            } else if (lastOp != "(") {
                // Replace existing basic/power operator with new one
                currentList[currentList.size - 1] = CalcToken.OperatorToken(
                    id = UUID.randomUUID().toString(),
                    operator = op
                )
            }
        } else {
            // Ensure last number is not empty
            val lastNum = currentList.last() as CalcToken.NumberToken
            if (lastNum.valueString.isNotEmpty()) {
                currentList.add(
                    CalcToken.OperatorToken(
                        id = UUID.randomUUID().toString(),
                        operator = op
                    )
                )
            }
        }
        _activeTokens.value = currentList
        recalculateInstantResult()
        clearInteractivePopups()
    }

    fun onScientificFunctionClicked(func: String) {
        val currentList = _activeTokens.value.toMutableList()
        currentList.add(
            CalcToken.OperatorToken(
                id = UUID.randomUUID().toString(),
                operator = func
            )
        )
        currentList.add(
            CalcToken.OperatorToken(
                id = UUID.randomUUID().toString(),
                operator = "("
            )
        )
        _activeTokens.value = currentList
        recalculateInstantResult()
        clearInteractivePopups()
    }

    fun onConstantClicked(constant: String) {
        val currentList = _activeTokens.value.toMutableList()
        currentList.add(
            CalcToken.OperatorToken(
                id = UUID.randomUUID().toString(),
                operator = constant
            )
        )
        _activeTokens.value = currentList
        recalculateInstantResult()
        clearInteractivePopups()
    }

    fun onPowerClicked() {
        onOperatorClicked("^")
    }

    fun onSquareClicked() {
        val currentList = _activeTokens.value.toMutableList()
        if (currentList.isEmpty()) return
        val last = currentList.last()
        val canSquare = last is CalcToken.NumberToken ||
            (last is CalcToken.OperatorToken && (last.operator == ")" || last.operator in ScientificExpressionEvaluator.SCIENTIFIC_CONSTANTS))
        if (!canSquare) return

        currentList.add(
            CalcToken.OperatorToken(
                id = UUID.randomUUID().toString(),
                operator = "^"
            )
        )
        currentList.add(
            CalcToken.NumberToken(
                id = UUID.randomUUID().toString(),
                valueString = "2",
                currency = defaultInputCurrency.value
            )
        )
        _activeTokens.value = currentList
        recalculateInstantResult()
        clearInteractivePopups()
    }

    fun onParenthesisClicked(paren: String) {
        val currentList = _activeTokens.value.toMutableList()
        currentList.add(
            CalcToken.OperatorToken(
                id = UUID.randomUUID().toString(),
                operator = paren
            )
        )
        _activeTokens.value = currentList
        recalculateInstantResult()
        clearInteractivePopups()
    }

    fun onPercentClicked() {
        val currentList = _activeTokens.value.toMutableList()
        if (currentList.isEmpty()) return
        val lastIndex = currentList.size - 1
        val lastToken = currentList[lastIndex]
        if (lastToken is CalcToken.NumberToken) {
            val doubleValue = lastToken.parsedValue
            val percentValue = doubleValue / 100.0

            // Format to localized standard format with comma
            val formatted = String.format(Locale.US, "%.6f", percentValue).trimEnd('0')
            val valueString = if (formatted.endsWith(".")) {
                formatted.dropLast(1).replace(".", ",")
            } else {
                formatted.replace(".", ",")
            }

            currentList[lastIndex] = lastToken.copy(valueString = valueString)
            _activeTokens.value = currentList
            recalculateInstantResult()
            clearInteractivePopups()
        }
    }

    fun onDeleteClicked() {
        val currentList = _activeTokens.value.toMutableList()
        if (currentList.isEmpty()) return

        val lastIndex = currentList.size - 1
        val lastToken = currentList[lastIndex]

        if (lastToken is CalcToken.NumberToken) {
            if (lastToken.valueString.length > 1) {
                val updatedString = lastToken.valueString.dropLast(1)
                currentList[lastIndex] = lastToken.copy(valueString = updatedString)
            } else {
                currentList.removeAt(lastIndex)
            }
        } else {
            currentList.removeAt(lastIndex)
            // If we just removed '(' that belonged to a scientific function (e.g. "sin", "("), remove the function too
            if (lastToken is CalcToken.OperatorToken && lastToken.operator == "(" && currentList.isNotEmpty()) {
                val prev = currentList.last()
                if (prev is CalcToken.OperatorToken && prev.operator in ScientificExpressionEvaluator.SCIENTIFIC_FUNCTIONS) {
                    currentList.removeAt(currentList.size - 1)
                }
            }
        }
        _activeTokens.value = currentList
        recalculateInstantResult()
        clearInteractivePopups()
    }

    fun onClearClicked() {
        _activeTokens.value = emptyList()
        _instantResultVes.value = 0.0
        _isScientificExpression.value = false
        _scientificResult.value = 0.0
        clearInteractivePopups()
    }

    fun clearInteractivePopups() {
        _activeTapTokenId.value = null
        _activeLongPressTokenId.value = null
    }

    // Single Tap: show tooltip with the individual number's conversion in BS (Bolívares)
    fun onTokenTapped(tokenId: String) {
        _activeLongPressTokenId.value = null
        _activeTapTokenId.value = if (_activeTapTokenId.value == tokenId) null else tokenId
    }

    // Long Press: show selection dropdown/pill panel for another currency
    fun onTokenLongPressed(tokenId: String) {
        _activeTapTokenId.value = null
        _activeLongPressTokenId.value = if (_activeLongPressTokenId.value == tokenId) null else tokenId
    }

    // Alter currency type of a specific number token
    fun setTokenCurrency(tokenId: String, currency: CurrencyType) {
        val currentList = _activeTokens.value.map { token ->
            if (token is CalcToken.NumberToken && token.id == tokenId) {
                token.copy(currency = currency)
            } else {
                token
            }
        }
        _activeTokens.value = currentList
        _activeLongPressTokenId.value = null
        recalculateInstantResult()
    }

    // Equal button pressed: evaluates formula finally, stores it into Room history, and clears or sets result as current
    fun onEqualClicked() {
        val tokens = _activeTokens.value
        if (tokens.isEmpty()) return

        val displayExpr = buildDisplayExpression(tokens)

        if (_isScientificExpression.value) {
            val sciVal = _scientificResult.value
            if (sciVal.isNaN() || sciVal.isInfinite()) {
                return
            }
            val formattedSci = formatScientificValue(sciVal)
            viewModelScope.launch {
                repository.addHistoryItem(
                    expression = displayExpr,
                    result = formattedSci
                )
            }

            val rawFormatted = String.format(Locale.US, "%.6f", sciVal)
                .trimEnd('0')
                .trimEnd('.')
                .replace(".", ",")
            _activeTokens.value = listOf(
                CalcToken.NumberToken(
                    id = UUID.randomUUID().toString(),
                    valueString = if (rawFormatted == "-0") "0" else rawFormatted,
                    currency = defaultInputCurrency.value
                )
            )
            recalculateInstantResult()
            clearInteractivePopups()
            return
        }

        // Evaluate currency expression
        val finalVes = _instantResultVes.value
        val targetCurr = _targetResultCurrency.value
        val finalResVal = when (targetCurr) {
            CurrencyType.VES -> finalVes
            CurrencyType.USD, CurrencyType.USDT -> if (_usdToVes.value > 0.0) finalVes / _usdToVes.value else 0.0
            CurrencyType.EUR -> if (_eurToVes.value > 0.0) finalVes / _eurToVes.value else 0.0
        }
        val formattedResult = "${formatValue(finalResVal)} ${targetCurr.symbol}"

        viewModelScope.launch {
            repository.addHistoryItem(
                expression = displayExpr,
                result = formattedResult
            )
        }

        // Leave final result as a single token for continuation
        val resultString = String.format(Locale.US, "%.2f", finalResVal).replace(".", ",")
        _activeTokens.value = listOf(
            CalcToken.NumberToken(
                id = UUID.randomUUID().toString(),
                valueString = resultString,
                currency = targetCurr
            )
        )
        recalculateInstantResult()
        clearInteractivePopups()
    }

    fun deleteHistoryItem(id: Int) {
        viewModelScope.launch {
            repository.deleteHistoryItem(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    // Internal calculation engine
    private fun recalculateInstantResult() {
        val tokens = _activeTokens.value
        if (tokens.isEmpty()) {
            _instantResultVes.value = 0.0
            _isScientificExpression.value = false
            _scientificResult.value = 0.0
            return
        }

        val hasScientific = tokens.any { token ->
            token is CalcToken.OperatorToken && ScientificExpressionEvaluator.isScientificToken(token.operator)
        }
        _isScientificExpression.value = hasScientific

        if (hasScientific) {
            // Evaluate scientific expressions using exact numeric values (dimensionless math)
            val rawTokens = tokens.map { token ->
                when (token) {
                    is CalcToken.NumberToken -> token.parsedValue
                    is CalcToken.OperatorToken -> token.operator
                }
            }
            val result = ScientificExpressionEvaluator.evaluate(rawTokens, _isDegreeMode.value)
            _scientificResult.value = result
            _instantResultVes.value = if (result.isNaN() || result.isInfinite()) 0.0 else result
            return
        }

        val usdRate = _usdToVes.value
        val eurRate = _eurToVes.value

        // Transform tokens to simplified tokens list, with values resolved to VES
        val simplified = tokens.map { token ->
            when (token) {
                is CalcToken.NumberToken -> {
                    val valueExpressed = token.parsedValue
                    when (token.currency) {
                        CurrencyType.USD, CurrencyType.USDT -> valueExpressed * usdRate
                        CurrencyType.EUR -> valueExpressed * eurRate
                        CurrencyType.VES -> valueExpressed
                    }
                }
                is CalcToken.OperatorToken -> token.operator
            }
        }

        val evaluated = ScientificExpressionEvaluator.evaluate(simplified, _isDegreeMode.value)
        _instantResultVes.value = if (evaluated.isNaN() || evaluated.isInfinite()) 0.0 else evaluated
        _scientificResult.value = _instantResultVes.value
    }

    // Builds a user-friendly visual representation of the active calculation formula
    private fun buildDisplayExpression(tokens: List<CalcToken>): String {
        val sb = StringBuilder()
        tokens.forEachIndexed { index, token ->
            val text = when (token) {
                is CalcToken.NumberToken -> token.valueString
                is CalcToken.OperatorToken -> token.operator
            }
            if (index > 0) {
                val prev = tokens[index - 1]
                val attachDirectly =
                    (prev is CalcToken.OperatorToken && prev.operator in ScientificExpressionEvaluator.SCIENTIFIC_FUNCTIONS && text == "(") ||
                    (prev is CalcToken.OperatorToken && prev.operator == "(") ||
                    text == ")"
                if (!attachDirectly) {
                    sb.append(" ")
                }
            }
            sb.append(text)
        }
        return sb.toString()
    }

    // Custom formatting function to comply exactly with "Quiero que me expreses los decimales con comas, no utilices el punto para expresar decimales"
    // Also groups thousands with dot e.g., 1.234,56
    fun formatValue(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "0,00"
        val parts = String.format(Locale.US, "%.2f", value).split(".")
        val integerPart = parts.getOrNull(0) ?: "0"
        val decimalPart = parts.getOrNull(1) ?: "00"

        val isNegative = integerPart.startsWith("-")
        val absInt = if (isNegative) integerPart.substring(1) else integerPart
        val formattedAbsInt = absInt.reversed().chunked(3).joinToString(".").reversed()
        val finalInt = if (isNegative) "-$formattedAbsInt" else formattedAbsInt

        return "$finalInt,$decimalPart"
    }

    // Formatting for scientific results: up to 6 decimal places without trailing zeros, comma decimal separator
    fun formatScientificValue(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "Error"
        val absVal = kotlin.math.abs(value)
        if (absVal != 0.0 && (absVal >= 1e12 || absVal < 1e-6)) {
            return String.format(Locale.US, "%.4E", value).replace(".", ",")
        }
        val fixed = String.format(Locale.US, "%.6f", value)
        val parts = fixed.split(".")
        val integerPart = parts.getOrNull(0) ?: "0"
        val rawDecimal = (parts.getOrNull(1) ?: "").trimEnd('0')

        val isNegative = integerPart.startsWith("-")
        val absInt = if (isNegative) integerPart.substring(1) else integerPart
        val formattedAbsInt = absInt.reversed().chunked(3).joinToString(".").reversed()
        val finalInt = if (isNegative && (absInt != "0" || rawDecimal.isNotEmpty())) "-$formattedAbsInt" else formattedAbsInt

        return if (rawDecimal.isEmpty()) finalInt else "$finalInt,$rawDecimal"
    }

    fun getTokenValueInVes(token: CalcToken.NumberToken): Double {
        val value = token.parsedValue
        return when (token.currency) {
            CurrencyType.USD, CurrencyType.USDT -> value * _usdToVes.value
            CurrencyType.EUR -> value * _eurToVes.value
            CurrencyType.VES -> value
        }
    }
}
