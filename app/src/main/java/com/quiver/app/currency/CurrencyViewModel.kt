package com.quiver.app.currency

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.quiver.app.currency.data.Cached
import com.quiver.app.currency.data.Connectivity
import com.quiver.app.currency.data.Currency
import com.quiver.app.currency.data.CurrencyRepository
import com.quiver.app.currency.data.RatePoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Generic async UI state. */
sealed interface Ui<out T> {
    data object Loading : Ui<Nothing>
    data class Error(val message: String) : Ui<Nothing>
    data class Data<T>(val value: T) : Ui<T>
}

enum class HistoryRange(val days: Int, val label: String) {
    D30(30, "30 days"),
    D60(60, "60 days"),
    D90(90, "90 days"),
}

class CurrencyViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = CurrencyRepository(app)

    // --- Converter tab ---
    // Remembered across launches: what you last converted, and between which currencies.
    private val prefs = app.getSharedPreferences("currency_converter", android.content.Context.MODE_PRIVATE)
    var amount by mutableStateOf(prefs.getString("amount", "100") ?: "100")
        private set
    var from by mutableStateOf(prefs.getString("from", "USD") ?: "USD")
        private set
    var to by mutableStateOf(prefs.getString("to", "INR") ?: "INR")
        private set

    fun updateAmount(v: String) { amount = v; prefs.edit().putString("amount", v).apply() }
    private fun saveCodes() = prefs.edit().putString("from", from).putString("to", to).apply()
    var range by mutableStateOf(HistoryRange.D30)
        private set

    private val _converter = MutableStateFlow<Ui<Cached<List<Currency>>>>(Ui.Loading)
    val converter = _converter.asStateFlow()
    private val _series = MutableStateFlow<Ui<Cached<List<RatePoint>>>>(Ui.Loading)
    val series = _series.asStateFlow()

    // --- Rates tab ---
    var ratesBase by mutableStateOf("INR")
        private set
    private val _rates = MutableStateFlow<Ui<Cached<List<Currency>>>>(Ui.Loading)
    val rates = _rates.asStateFlow()

    private var started = false

    /** Loads rates once, lazily — so the Frankfurter API is only hit when the
     *  Currency app is actually used (or its tile is on the Home dashboard),
     *  not on every launch. Safe to call repeatedly. */
    fun ensureLoaded() {
        if (started) return
        started = true
        loadConverter()
        loadSeries()
        loadRates()
    }

    fun selectFrom(code: String) { from = code; saveCodes(); loadConverter(); loadSeries() }
    fun selectTo(code: String) { to = code; saveCodes(); loadSeries() }
    fun swap() { val f = from; from = to; to = f; saveCodes(); loadConverter(); loadSeries() }
    fun selectRange(r: HistoryRange) { range = r; loadSeries() }
    fun selectRatesBase(code: String) { ratesBase = code; loadRates() }

    fun loadConverter() {
        _converter.value = Ui.Loading
        viewModelScope.launch { _converter.value = attempt { repo.ratesWithNames(from) } }
    }

    fun loadSeries() {
        _series.value = Ui.Loading
        viewModelScope.launch { _series.value = attempt { repo.timeSeries(from, to, range.days) } }
    }

    fun loadRates() {
        _rates.value = Ui.Loading
        viewModelScope.launch { _rates.value = attempt { repo.ratesWithNames(ratesBase) } }
    }

    /** Pull-to-refresh: reload without flashing the full-screen spinner. */
    suspend fun refreshRates() {
        _rates.value = attempt { repo.ratesWithNames(ratesBase) }
    }

    fun online(): Boolean = Connectivity.isOnline(getApplication())

    /** Rate of 1 [from] in [to], from the loaded converter list. */
    fun rateOf(to: String, list: List<Currency>): Double? =
        if (to == from) 1.0 else list.firstOrNull { it.symbol == to }?.rate

    private suspend fun <T> attempt(block: suspend () -> T): Ui<T> =
        try {
            Ui.Data(block())
        } catch (e: Exception) {
            Ui.Error(e.message ?: "Couldn't load rates.")
        }
}
