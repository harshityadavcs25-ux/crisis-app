package app.crisis.feature.downloads

import android.content.Context
import org.json.JSONArray

data class CountryEntry(
    val code: String,
    val name: String,
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double
)

object CountryCatalog {
    private var allCountries: List<CountryEntry>? = null

    @Synchronized
    fun getCountries(context: Context): List<CountryEntry> {
        if (allCountries != null) return allCountries!!

        val list = mutableListOf<CountryEntry>()
        try {
            val jsonString = context.assets.open("countries.json").use { input ->
                input.bufferedReader().use { it.readText() }
            }
            val array = JSONArray(jsonString)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    CountryEntry(
                        code = obj.getString("code"),
                        name = obj.getString("name"),
                        north = obj.getDouble("north"),
                        south = obj.getDouble("south"),
                        east = obj.getDouble("east"),
                        west = obj.getDouble("west")
                    )
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("CountryCatalog", "Error reading countries.json", e)
        }
        allCountries = list
        return list
    }

    fun search(context: Context, query: String): List<CountryEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return getCountries(context).filter {
            it.name.lowercase().contains(q) || it.code.lowercase() == q
        }
    }

    fun getByCode(context: Context, code: String): CountryEntry? {
        val c = code.trim().uppercase()
        return getCountries(context).firstOrNull { it.code == c }
    }
}
