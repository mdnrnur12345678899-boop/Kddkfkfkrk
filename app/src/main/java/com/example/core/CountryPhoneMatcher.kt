package com.example.core

import com.example.data.model.NumberRequestData
import java.util.Locale

data class CountryInfo(
    val code: String,
    val name: String,
    val dialCode: String,
    val timezone: String = "America/New_York",
    val tzOffsetMinutes: Int = 240
)

object CountryPhoneMatcher {

    private val rawCountries: List<CountryInfo> = listOf(
        // NANP specific area codes (must appear before +1)
        CountryInfo("DO", "Dominican Republic", "+1809", "America/Santo_Domingo", 240),
        CountryInfo("DO", "Dominican Republic", "+1829", "America/Santo_Domingo", 240),
        CountryInfo("DO", "Dominican Republic", "+1849", "America/Santo_Domingo", 240),
        CountryInfo("JM", "Jamaica", "+1876", "America/Jamaica", 300),
        CountryInfo("JM", "Jamaica", "+1658", "America/Jamaica", 300),
        CountryInfo("PR", "Puerto Rico", "+1787", "America/Puerto_Rico", 240),
        CountryInfo("PR", "Puerto Rico", "+1939", "America/Puerto_Rico", 240),
        CountryInfo("TT", "Trinidad and Tobago", "+1868", "America/Port_of_Spain", 240),
        CountryInfo("BS", "Bahamas", "+1242", "America/Nassau", 300),
        CountryInfo("BB", "Barbados", "+1246", "America/Barbados", 240),
        CountryInfo("AG", "Antigua and Barbuda", "+1268", "America/Antigua", 240),
        CountryInfo("KY", "Cayman Islands", "+1345", "America/Cayman", 300),
        CountryInfo("BM", "Bermuda", "+1441", "Atlantic/Bermuda", 240),
        CountryInfo("GD", "Grenada", "+1473", "America/Grenada", 240),
        CountryInfo("LC", "Saint Lucia", "+1758", "America/St_Lucia", 240),
        CountryInfo("DM", "Dominica", "+1767", "America/Dominica", 240),
        CountryInfo("VC", "Saint Vincent and the Grenadines", "+1784", "America/St_Vincent", 240),
        CountryInfo("KN", "Saint Kitts and Nevis", "+1869", "America/St_Kitts", 240),

        // 3-digit dial codes
        CountryInfo("BD", "Bangladesh", "+880", "Asia/Dhaka", -360),
        CountryInfo("NP", "Nepal", "+977", "Asia/Kathmandu", -345),
        CountryInfo("MN", "Mongolia", "+976", "Asia/Ulaanbaatar", -480),
        CountryInfo("BT", "Bhutan", "+975", "Asia/Thimphu", -360),
        CountryInfo("QA", "Qatar", "+974", "Asia/Qatar", -180),
        CountryInfo("BH", "Bahrain", "+973", "Asia/Bahrain", -180),
        CountryInfo("IL", "Israel", "+972", "Asia/Jerusalem", -120),
        CountryInfo("AE", "United Arab Emirates", "+971", "Asia/Dubai", -240),
        CountryInfo("PS", "Palestine", "+970", "Asia/Hebron", -120),
        CountryInfo("OM", "Oman", "+968", "Asia/Muscat", -240),
        CountryInfo("YE", "Yemen", "+967", "Asia/Aden", -180),
        CountryInfo("SA", "Saudi Arabia", "+966", "Asia/Riyadh", -180),
        CountryInfo("KW", "Kuwait", "+965", "Asia/Kuwait", -180),
        CountryInfo("IQ", "Iraq", "+964", "Asia/Baghdad", -180),
        CountryInfo("SY", "Syria", "+963", "Asia/Damascus", -180),
        CountryInfo("JO", "Jordan", "+962", "Asia/Amman", -180),
        CountryInfo("LB", "Lebanon", "+961", "Asia/Beirut", -120),
        CountryInfo("MV", "Maldives", "+960", "Indian/Maldives", -300),
        CountryInfo("UZ", "Uzbekistan", "+998", "Asia/Tashkent", -300),
        CountryInfo("KG", "Kyrgyzstan", "+996", "Asia/Bishkek", -360),
        CountryInfo("GE", "Georgia", "+995", "Asia/Tbilisi", -240),
        CountryInfo("AZ", "Azerbaijan", "+994", "Asia/Baku", -240),
        CountryInfo("TM", "Turkmenistan", "+993", "Asia/Ashgabat", -300),
        CountryInfo("TJ", "Tajikistan", "+992", "Asia/Dushanbe", -300),
        CountryInfo("TW", "Taiwan", "+886", "Asia/Taipei", -480),
        CountryInfo("LA", "Laos", "+856", "Asia/Vientiane", -420),
        CountryInfo("KH", "Cambodia", "+855", "Asia/Phnom_Penh", -420),
        CountryInfo("MO", "Macau", "+853", "Asia/Macau", -480),
        CountryInfo("HK", "Hong Kong", "+852", "Asia/Hong_Kong", -480),
        CountryInfo("KP", "North Korea", "+850", "Asia/Pyongyang", -540),
        CountryInfo("PF", "French Polynesia", "+689", "Pacific/Tahiti", 600),
        CountryInfo("NC", "New Caledonia", "+687", "Pacific/Noumea", -660),
        CountryInfo("WS", "Samoa", "+685", "Pacific/Apia", -780),
        CountryInfo("FJ", "Fiji", "+679", "Pacific/Fiji", -720),
        CountryInfo("VU", "Vanuatu", "+678", "Pacific/Efate", -660),
        CountryInfo("SB", "Solomon Islands", "+677", "Pacific/Guadalcanal", -660),
        CountryInfo("TO", "Tonga", "+676", "Pacific/Tongatapu", -780),
        CountryInfo("PG", "Papua New Guinea", "+675", "Pacific/Port_Moresby", -600),
        CountryInfo("BN", "Brunei", "+673", "Asia/Brunei", -480),
        CountryInfo("TL", "Timor-Leste", "+670", "Asia/Dili", -540),
        CountryInfo("UY", "Uruguay", "+598", "America/Montevideo", 180),
        CountryInfo("SR", "Suriname", "+597", "America/Paramaribo", 180),
        CountryInfo("MQ", "Martinique", "+596", "America/Martinique", 240),
        CountryInfo("PY", "Paraguay", "+595", "America/Asuncion", 240),
        CountryInfo("GF", "French Guiana", "+594", "America/Cayenne", 180),
        CountryInfo("EC", "Ecuador", "+593", "America/Guayaquil", 300),
        CountryInfo("GY", "Guyana", "+592", "America/Guyana", 240),
        CountryInfo("BO", "Bolivia", "+591", "America/La_Paz", 240),
        CountryInfo("GP", "Guadeloupe", "+590", "America/Guadeloupe", 240),
        CountryInfo("HT", "Haiti", "+509", "America/Port-au-Prince", 300),
        CountryInfo("PA", "Panama", "+507", "America/Panama", 300),
        CountryInfo("CR", "Costa Rica", "+506", "America/Costa_Rica", 360),
        CountryInfo("NI", "Nicaragua", "+505", "America/Managua", 360),
        CountryInfo("HN", "Honduras", "+504", "America/Tegucigalpa", 360),
        CountryInfo("SV", "El Salvador", "+503", "America/El_Salvador", 360),
        CountryInfo("GT", "Guatemala", "+502", "America/Guatemala", 360),
        CountryInfo("BZ", "Belize", "+501", "America/Belize", 360),
        CountryInfo("LI", "Liechtenstein", "+423", "Europe/Vaduz", -60),
        CountryInfo("SK", "Slovakia", "+421", "Europe/Bratislava", -60),
        CountryInfo("CZ", "Czechia", "+420", "Europe/Prague", -60),
        CountryInfo("MK", "North Macedonia", "+389", "Europe/Skopje", -60),
        CountryInfo("BA", "Bosnia and Herzegovina", "+387", "Europe/Sarajevo", -60),
        CountryInfo("SI", "Slovenia", "+386", "Europe/Ljubljana", -60),
        CountryInfo("HR", "Croatia", "+385", "Europe/Zagreb", -60),
        CountryInfo("XK", "Kosovo", "+383", "Europe/Belgrade", -60),
        CountryInfo("ME", "Montenegro", "+382", "Europe/Podgorica", -60),
        CountryInfo("RS", "Serbia", "+381", "Europe/Belgrade", -60),
        CountryInfo("UA", "Ukraine", "+380", "Europe/Kyiv", -120),
        CountryInfo("SM", "San Marino", "+378", "Europe/San_Marino", -60),
        CountryInfo("MC", "Monaco", "+377", "Europe/Monaco", -60),
        CountryInfo("AD", "Andorra", "+376", "Europe/Andorra", -60),
        CountryInfo("BY", "Belarus", "+375", "Europe/Minsk", -180),
        CountryInfo("AM", "Armenia", "+374", "Asia/Yerevan", -240),
        CountryInfo("MD", "Moldova", "+373", "Europe/Chisinau", -120),
        CountryInfo("EE", "Estonia", "+372", "Europe/Tallinn", -120),
        CountryInfo("LV", "Latvia", "+371", "Europe/Riga", -120),
        CountryInfo("LT", "Lithuania", "+370", "Europe/Vilnius", -120),
        CountryInfo("BG", "Bulgaria", "+359", "Europe/Sofia", -120),
        CountryInfo("FI", "Finland", "+358", "Europe/Helsinki", -120),
        CountryInfo("CY", "Cyprus", "+357", "Asia/Nicosia", -120),
        CountryInfo("MT", "Malta", "+356", "Europe/Malta", -60),
        CountryInfo("AL", "Albania", "+355", "Europe/Tirane", -60),
        CountryInfo("IS", "Iceland", "+354", "Atlantic/Reykjavik", 0),
        CountryInfo("IE", "Ireland", "+353", "Europe/Dublin", 0),
        CountryInfo("LU", "Luxembourg", "+352", "Europe/Luxembourg", -60),
        CountryInfo("PT", "Portugal", "+351", "Europe/Lisbon", 0),
        CountryInfo("GI", "Gibraltar", "+350", "Europe/Gibraltar", -60),
        CountryInfo("GL", "Greenland", "+299", "America/Nuuk", 120),
        CountryInfo("FO", "Faroe Islands", "+298", "Atlantic/Faroe", 0),
        CountryInfo("AW", "Aruba", "+297", "America/Aruba", 240),
        CountryInfo("ER", "Eritrea", "+291", "Africa/Asmara", -180),
        CountryInfo("KM", "Comoros", "+269", "Indian/Comoro", -180),
        CountryInfo("SZ", "Eswatini", "+268", "Africa/Mbabane", -120),
        CountryInfo("BW", "Botswana", "+267", "Africa/Gaborone", -120),
        CountryInfo("LS", "Lesotho", "+266", "Africa/Maseru", -120),
        CountryInfo("MW", "Malawi", "+265", "Africa/Blantyre", -120),
        CountryInfo("NA", "Namibia", "+264", "Africa/Windhoek", -120),
        CountryInfo("ZW", "Zimbabwe", "+263", "Africa/Harare", -120),
        CountryInfo("RE", "Reunion", "+262", "Indian/Reunion", -240),
        CountryInfo("MG", "Madagascar", "+261", "Indian/Antananarivo", -180),
        CountryInfo("ZM", "Zambia", "+260", "Africa/Lusaka", -120),
        CountryInfo("MZ", "Mozambique", "+258", "Africa/Maputo", -120),
        CountryInfo("BI", "Burundi", "+257", "Africa/Bujumbura", -120),
        CountryInfo("UG", "Uganda", "+256", "Africa/Kampala", -180),
        CountryInfo("TZ", "Tanzania", "+255", "Africa/Dar_es_Salaam", -180),
        CountryInfo("KE", "Kenya", "+254", "Africa/Nairobi", -180),
        CountryInfo("DJ", "Djibouti", "+253", "Africa/Djibouti", -180),
        CountryInfo("SO", "Somalia", "+252", "Africa/Mogadishu", -180),
        CountryInfo("ET", "Ethiopia", "+251", "Africa/Addis_Ababa", -180),
        CountryInfo("RW", "Rwanda", "+250", "Africa/Kigali", -120),
        CountryInfo("SD", "Sudan", "+249", "Africa/Khartoum", -120),
        CountryInfo("SC", "Seychelles", "+248", "Indian/Mahe", -240),
        CountryInfo("GW", "Guinea-Bissau", "+245", "Africa/Bissau", 0),
        CountryInfo("AO", "Angola", "+244", "Africa/Luanda", -60),
        CountryInfo("CD", "DR Congo", "+243", "Africa/Kinshasa", -60),
        CountryInfo("CG", "Republic of the Congo", "+242", "Africa/Brazzaville", -60),
        CountryInfo("GA", "Gabon", "+241", "Africa/Libreville", -60),
        CountryInfo("GQ", "Equatorial Guinea", "+240", "Africa/Malabo", -60),
        CountryInfo("ST", "Sao Tome and Principe", "+239", "Africa/Sao_Tome", 0),
        CountryInfo("CV", "Cape Verde", "+238", "Atlantic/Cape_Verde", 60),
        CountryInfo("CM", "Cameroon", "+237", "Africa/Douala", -60),
        CountryInfo("CF", "Central African Republic", "+236", "Africa/Bangui", -60),
        CountryInfo("TD", "Chad", "+235", "Africa/Ndjamena", -60),
        CountryInfo("NG", "Nigeria", "+234", "Africa/Lagos", -60),
        CountryInfo("GH", "Ghana", "+233", "Africa/Accra", 0),
        CountryInfo("SL", "Sierra Leone", "+232", "Africa/Freetown", 0),
        CountryInfo("LR", "Liberia", "+231", "Africa/Monrovia", 0),
        CountryInfo("MU", "Mauritius", "+230", "Indian/Mauritius", -240),
        CountryInfo("BJ", "Benin", "+229", "Africa/Porto-Novo", -60),
        CountryInfo("TG", "Togo", "+228", "Africa/Lome", 0),
        CountryInfo("NE", "Niger", "+227", "Africa/Niamey", -60),
        CountryInfo("BF", "Burkina Faso", "+226", "Africa/Ouagadougou", 0),
        CountryInfo("CI", "Ivory Coast", "+225", "Africa/Abidjan", 0),
        CountryInfo("GN", "Guinea", "+224", "Africa/Conakry", 0),
        CountryInfo("ML", "Mali", "+223", "Africa/Bamako", 0),
        CountryInfo("MR", "Mauritania", "+222", "Africa/Nouakchott", 0),
        CountryInfo("SN", "Senegal", "+221", "Africa/Dakar", 0),
        CountryInfo("GM", "Gambia", "+220", "Africa/Banjul", 0),
        CountryInfo("LY", "Libya", "+218", "Africa/Tripoli", -120),
        CountryInfo("TN", "Tunisia", "+216", "Africa/Tunis", -60),
        CountryInfo("DZ", "Algeria", "+213", "Africa/Algiers", -60),
        CountryInfo("MA", "Morocco", "+212", "Africa/Casablanca", -60),
        CountryInfo("SS", "South Sudan", "+211", "Africa/Juba", -120),

        // 2-digit dial codes (and +76/+77 Kazakhstan before +7)
        CountryInfo("KZ", "Kazakhstan", "+77", "Asia/Almaty", -300),
        CountryInfo("KZ", "Kazakhstan", "+76", "Asia/Almaty", -300),
        CountryInfo("IR", "Iran", "+98", "Asia/Tehran", -210),
        CountryInfo("MM", "Myanmar", "+95", "Asia/Yangon", -390),
        CountryInfo("LK", "Sri Lanka", "+94", "Asia/Colombo", -330),
        CountryInfo("AF", "Afghanistan", "+93", "Asia/Kabul", -270),
        CountryInfo("PK", "Pakistan", "+92", "Asia/Karachi", -300),
        CountryInfo("IN", "India", "+91", "Asia/Kolkata", -330),
        CountryInfo("TR", "Turkey", "+90", "Europe/Istanbul", -180),
        CountryInfo("CN", "China", "+86", "Asia/Shanghai", -480),
        CountryInfo("VN", "Vietnam", "+84", "Asia/Ho_Chi_Minh", -420),
        CountryInfo("KR", "South Korea", "+82", "Asia/Seoul", -540),
        CountryInfo("JP", "Japan", "+81", "Asia/Tokyo", -540),
        CountryInfo("TH", "Thailand", "+66", "Asia/Bangkok", -420),
        CountryInfo("SG", "Singapore", "+65", "Asia/Singapore", -480),
        CountryInfo("NZ", "New Zealand", "+64", "Pacific/Auckland", -780),
        CountryInfo("PH", "Philippines", "+63", "Asia/Manila", -480),
        CountryInfo("ID", "Indonesia", "+62", "Asia/Jakarta", -420),
        CountryInfo("AU", "Australia", "+61", "Australia/Sydney", -660),
        CountryInfo("MY", "Malaysia", "+60", "Asia/Kuala_Lumpur", -480),
        CountryInfo("VE", "Venezuela", "+58", "America/Caracas", 240),
        CountryInfo("CO", "Colombia", "+57", "America/Bogota", 300),
        CountryInfo("CL", "Chile", "+56", "America/Santiago", 180),
        CountryInfo("BR", "Brazil", "+55", "America/Sao_Paulo", 180),
        CountryInfo("AR", "Argentina", "+54", "America/Argentina/Buenos_Aires", 180),
        CountryInfo("CU", "Cuba", "+53", "America/Havana", 300),
        CountryInfo("MX", "Mexico", "+52", "America/Mexico_City", 360),
        CountryInfo("PE", "Peru", "+51", "America/Lima", 300),
        CountryInfo("DE", "Germany", "+49", "Europe/Berlin", -60),
        CountryInfo("PL", "Poland", "+48", "Europe/Warsaw", -60),
        CountryInfo("NO", "Norway", "+47", "Europe/Oslo", -60),
        CountryInfo("SE", "Sweden", "+46", "Europe/Stockholm", -60),
        CountryInfo("DK", "Denmark", "+45", "Europe/Copenhagen", -60),
        CountryInfo("GB", "United Kingdom", "+44", "Europe/London", 0),
        CountryInfo("AT", "Austria", "+43", "Europe/Vienna", -60),
        CountryInfo("CH", "Switzerland", "+41", "Europe/Zurich", -60),
        CountryInfo("RO", "Romania", "+40", "Europe/Bucharest", -120),
        CountryInfo("IT", "Italy", "+39", "Europe/Rome", -60),
        CountryInfo("HU", "Hungary", "+36", "Europe/Budapest", -60),
        CountryInfo("ES", "Spain", "+34", "Europe/Madrid", -60),
        CountryInfo("FR", "France", "+33", "Europe/Paris", -60),
        CountryInfo("BE", "Belgium", "+32", "Europe/Brussels", -60),
        CountryInfo("NL", "Netherlands", "+31", "Europe/Amsterdam", -60),
        CountryInfo("GR", "Greece", "+30", "Europe/Athens", -120),
        CountryInfo("ZA", "South Africa", "+27", "Africa/Johannesburg", -120),
        CountryInfo("EG", "Egypt", "+20", "Africa/Cairo", -120),

        // 1-digit dial codes
        CountryInfo("RU", "Russia", "+7", "Europe/Moscow", -180),
        CountryInfo("US", "United States", "+1", "America/New_York", 300)
    )

    private val countriesByPrefix: List<CountryInfo> =
        rawCountries.sortedByDescending { it.dialCode.removePrefix("+").length }

    private val countriesByCode: Map<String, CountryInfo> = buildMap {
        rawCountries.forEach { info ->
            val key = info.code.uppercase(Locale.US)
            if (!containsKey(key)) put(key, info)
        }
        put("UK", CountryInfo("GB", "United Kingdom", "+44", "Europe/London", 0))
        put("CA", CountryInfo("CA", "Canada", "+1", "America/Toronto", 300))
    }

    private val countriesByName: Map<String, CountryInfo> = buildMap {
        countriesByCode.values.forEach { info ->
            put(info.name.lowercase(Locale.US), info)
        }
        put("usa", CountryInfo("US", "United States", "+1", "America/New_York", 300))
        put("u.s.", CountryInfo("US", "United States", "+1", "America/New_York", 300))
        put("u.s.a.", CountryInfo("US", "United States", "+1", "America/New_York", 300))
        put("america", CountryInfo("US", "United States", "+1", "America/New_York", 300))
        put("united states of america", CountryInfo("US", "United States", "+1", "America/New_York", 300))
        put("canada", CountryInfo("CA", "Canada", "+1", "America/Toronto", 300))
        put("uk", CountryInfo("GB", "United Kingdom", "+44", "Europe/London", 0))
        put("england", CountryInfo("GB", "United Kingdom", "+44", "Europe/London", 0))
        put("britain", CountryInfo("GB", "United Kingdom", "+44", "Europe/London", 0))
        put("great britain", CountryInfo("GB", "United Kingdom", "+44", "Europe/London", 0))
        put("uae", CountryInfo("AE", "United Arab Emirates", "+971", "Asia/Dubai", -240))
        put("ksa", CountryInfo("SA", "Saudi Arabia", "+966", "Asia/Riyadh", -180))
        put("korea", CountryInfo("KR", "South Korea", "+82", "Asia/Seoul", -540))
        put("republic of korea", CountryInfo("KR", "South Korea", "+82", "Asia/Seoul", -540))
        put("cote d'ivoire", CountryInfo("CI", "Ivory Coast", "+225", "Africa/Abidjan", 0))
        put("côte d'ivoire", CountryInfo("CI", "Ivory Coast", "+225", "Africa/Abidjan", 0))
        put("czech republic", CountryInfo("CZ", "Czechia", "+420", "Europe/Prague", -60))
        put("turkiye", CountryInfo("TR", "Turkey", "+90", "Europe/Istanbul", -180))
        put("türkiye", CountryInfo("TR", "Turkey", "+90", "Europe/Istanbul", -180))
        put("burma", CountryInfo("MM", "Myanmar", "+95", "Asia/Yangon", -390))
        put("swaziland", CountryInfo("SZ", "Eswatini", "+268", "Africa/Mbabane", -120))
        put("viet nam", CountryInfo("VN", "Vietnam", "+84", "Asia/Ho_Chi_Minh", -420))
        put("russian federation", CountryInfo("RU", "Russia", "+7", "Europe/Moscow", -180))
        put("iran", CountryInfo("IR", "Iran", "+98", "Asia/Tehran", -210))
        put("syria", CountryInfo("SY", "Syria", "+963", "Asia/Damascus", -180))
        put("tanzania", CountryInfo("TZ", "Tanzania", "+255", "Africa/Dar_es_Salaam", -180))
        put("bolivia", CountryInfo("BO", "Bolivia", "+591", "America/La_Paz", 240))
        put("venezuela", CountryInfo("VE", "Venezuela", "+58", "America/Caracas", 240))
        put("democratic republic of the congo", CountryInfo("CD", "DR Congo", "+243", "Africa/Kinshasa", -60))
        put("congo", CountryInfo("CG", "Republic of the Congo", "+242", "Africa/Brazzaville", -60))
        put("macao", CountryInfo("MO", "Macau", "+853", "Asia/Macau", -480))
        put("palestinian territory", CountryInfo("PS", "Palestine", "+970", "Asia/Hebron", -120))
    }

    private val isoNamesToCode: Map<String, String> by lazy {
        buildMap {
            Locale.getISOCountries().forEach { iso ->
                val display = Locale("", iso).getDisplayCountry(Locale.ENGLISH).trim()
                if (display.isNotBlank()) {
                    put(display.lowercase(Locale.US), iso.uppercase(Locale.US))
                }
            }
        }
    }

    private val sortedNamedEntries: List<Pair<String, CountryInfo>> by lazy {
        countriesByName.entries
            .map { it.key to it.value }
            .sortedByDescending { it.first.length }
    }

    private val nanpCodes = setOf(
        "US", "CA", "DO", "JM", "PR", "TT", "BS", "BB", "AG", "KY", "BM", "GD", "LC", "DM", "VC", "KN"
    )

    fun allCountries(): List<CountryInfo> = countriesByCode.values.toList()

    fun countryFromPhone(phone: String?): CountryInfo? {
        if (phone.isNullOrBlank()) return null
        val digits = phone.filter { it.isDigit() }
        if (digits.isBlank()) return null
        return countriesByPrefix.firstOrNull { info ->
            digits.startsWith(info.dialCode.removePrefix("+"))
        }
    }

    fun countryFromCode(code: String?): CountryInfo? {
        val clean = code?.trim()?.uppercase(Locale.US).orEmpty()
        if (clean.isBlank()) return null
        countriesByCode[clean]?.let { return it }
        if (clean.length == 2 && clean.all { it.isLetter() } && clean in Locale.getISOCountries()) {
            val name = Locale("", clean).getDisplayCountry(Locale.ENGLISH).ifBlank { clean }
            return CountryInfo(clean, name, "", "America/New_York", 300)
        }
        return null
    }

    fun countryFromLabel(label: String?): CountryInfo? {
        val clean = label?.trim().orEmpty()
        if (clean.isBlank()) return null
        countryFromCode(clean)?.let { return it }
        val lower = clean.lowercase(Locale.US)
        countriesByName[lower]?.let { return it }
        isoNamesToCode[lower]?.let { code ->
            return countryFromCode(code)
        }
        // Handle API labels that include carrier/suffix, e.g. "Indonesia Telkomsel" or "United Kingdom +44"
        val wordHit = sortedNamedEntries.firstOrNull { (nameKey, _) ->
            nameKey.length >= 4 && Regex("(^|[^a-z])${Regex.escape(nameKey)}([^a-z]|$)").containsMatchIn(lower)
        }
        return wordHit?.second
    }

    /**
     * Resolves country using both the API's NumberRequestData.country metadata and the final phone number.
     * Ensures NANP (+1 -> CA/US/DO/etc.), +7 (RU vs KZ), and unlisted dial codes never misroute to US.
     */
    fun resolveCountry(
        allocatedNumber: NumberRequestData?,
        phoneFallback: String? = null
    ): CountryInfo? {
        val rawPhone = allocatedNumber?.let {
            it.fullNumber.ifBlank { it.noPlusNumber }
        }.orEmpty().ifBlank { phoneFallback.orEmpty() }
        val fromPhone = countryFromPhone(rawPhone)
        val fromLabel = countryFromLabel(allocatedNumber?.country)

        return when {
            fromPhone == null -> fromLabel
            fromLabel == null -> fromPhone
            fromLabel.code.equals(fromPhone.code, ignoreCase = true) -> fromPhone
            fromLabel.dialCode == fromPhone.dialCode -> fromLabel
            fromPhone.dialCode == "+1" && fromLabel.code in nanpCodes -> fromLabel
            fromPhone.dialCode == "+7" && fromLabel.code in setOf("RU", "KZ") -> fromLabel
            fromLabel.dialCode.isBlank() -> fromLabel.copy(
                dialCode = fromPhone.dialCode,
                timezone = fromPhone.timezone,
                tzOffsetMinutes = fromPhone.tzOffsetMinutes
            )
            else -> fromPhone
        }
    }
}
