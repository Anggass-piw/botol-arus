package id.botolarus.app.core

/** Katalog koridor kasar; ID harus sama dengan server/src/corridors.js. */
data class Corridor(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val kind: String,
)

object Corridors {
    val all: List<Corridor> = listOf(
        // Pulau / wilayah asal (blank spot)
        Corridor("kep-seribu", "Kepulauan Seribu", -5.85, 106.55, "island"),
        Corridor("karimunjawa", "Karimunjawa", -5.87, 110.43, "island"),
        Corridor("bawean", "Pulau Bawean", -5.78, 112.65, "island"),
        Corridor("masalembu", "Masalembu", -5.55, 114.43, "island"),
        Corridor("kangean", "Kangean", -6.9, 115.35, "island"),
        Corridor("sapeken", "Sapeken", -6.98, 115.9, "island"),
        Corridor("nusa-penida", "Nusa Penida", -8.73, 115.54, "island"),
        Corridor("lombok-utara", "Lombok Utara", -8.3, 116.45, "island"),
        Corridor("wakatobi", "Wakatobi", -5.55, 123.95, "island"),
        Corridor("banggai", "Kepulauan Banggai", -1.6, 123.5, "island"),
        Corridor("sula", "Kepulauan Sula", -2.0, 125.5, "island"),
        Corridor("tanimbar", "Kepulauan Tanimbar", -7.8, 131.0, "island"),
        Corridor("aru", "Kepulauan Aru", -6.2, 134.5, "island"),
        Corridor("raja-ampat", "Raja Ampat", -0.9, 131.3, "island"),
        Corridor("biak", "Biak", -1.1, 136.0, "island"),
        Corridor("natuna", "Natuna", 3.9, 108.2, "island"),
        Corridor("simeulue", "Simeulue", 2.6, 96.1, "island"),
        Corridor("mentawai", "Kepulauan Mentawai", -2.0, 99.6, "island"),
        Corridor("enggano", "Enggano", -5.4, 102.3, "island"),
        Corridor("rote", "Pulau Rote", -10.7, 123.1, "island"),
        Corridor("sabu", "Sabu Raijua", -10.5, 121.85, "island"),
        Corridor("alor", "Alor", -8.25, 124.7, "island"),
        Corridor("sangihe", "Sangihe", 3.55, 125.55, "island"),
        Corridor("talaud", "Talaud", 4.3, 126.8, "island"),

        // Pelabuhan transit / simpul Estafet
        Corridor("jakarta", "Pelabuhan Jakarta", -6.1, 106.85, "gateway"),
        Corridor("semarang", "Pelabuhan Semarang", -6.95, 110.42, "gateway"),
        Corridor("jepara", "Pelabuhan Jepara", -6.58, 110.66, "transit"),
        Corridor("surabaya", "Pelabuhan Surabaya", -7.2, 112.73, "gateway"),
        Corridor("denpasar", "Pelabuhan Benoa / Denpasar", -8.65, 115.22, "gateway"),
        Corridor("makassar", "Pelabuhan Makassar", -5.13, 119.43, "gateway"),
        Corridor("parepare", "Pelabuhan Parepare", -4.01, 119.63, "transit"),
        Corridor("bau-bau", "Pelabuhan Bau-Bau", -5.47, 122.63, "transit"),
        Corridor("kendari", "Pelabuhan Kendari", -3.99, 122.51, "transit"),
        Corridor("kupang", "Pelabuhan Kupang", -10.17, 123.6, "gateway"),
        Corridor("ambon", "Pelabuhan Ambon", -3.7, 128.18, "gateway"),
        Corridor("ternate", "Pelabuhan Ternate", 0.79, 127.38, "transit"),
        Corridor("manado", "Pelabuhan Manado", 1.49, 124.84, "transit"),
        Corridor("sorong", "Pelabuhan Sorong", -0.88, 131.26, "gateway"),
        Corridor("jayapura", "Pelabuhan Jayapura", -2.53, 140.72, "gateway"),
        Corridor("merauke", "Pelabuhan Merauke", -8.49, 140.4, "gateway"),
        Corridor("batam", "Pelabuhan Batam", 1.12, 104.05, "gateway"),
        Corridor("medan", "Pelabuhan Belawan / Medan", 3.6, 98.68, "gateway"),
        Corridor("sibolga", "Pelabuhan Sibolga", 1.74, 98.78, "transit"),
        Corridor("padang", "Pelabuhan Teluk Bayur / Padang", -0.95, 100.35, "gateway"),
        Corridor("bengkulu", "Pelabuhan Bengkulu", -3.79, 102.26, "transit"),
        Corridor("banda-aceh", "Pelabuhan Banda Aceh", 5.55, 95.32, "gateway"),
        Corridor("sabang", "Pelabuhan Sabang", 5.89, 95.32, "transit"),
        Corridor("tarakan", "Pelabuhan Tarakan", 3.33, 117.59, "transit"),
        Corridor("nunukan", "Pelabuhan Nunukan", 4.14, 117.66, "transit"),
        Corridor("banjarmasin", "Pelabuhan Banjarmasin", -3.32, 114.59, "transit"),
        Corridor("sampit", "Pelabuhan Sampit", -2.53, 112.95, "transit"),
        Corridor("kumai", "Pelabuhan Kumai", -2.74, 111.73, "transit"),
    )

    val byId: Map<String, Corridor> = all.associateBy { it.id }

    fun get(id: String): Corridor? = byId[id]

    fun name(id: String): String = byId[id]?.name ?: id

    fun isValid(id: String): Boolean = byId.containsKey(id)

    fun search(query: String): List<Corridor> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return all.filter { it.name.lowercase().contains(q) || it.id.contains(q) }.take(8)
    }
}
