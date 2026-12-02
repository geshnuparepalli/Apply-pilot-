package com.example.data

import com.example.model.TargetCountry

object JobMatchFilters {

    private val levelModifiers = setOf(
        "senior", "sr", "jr", "junior", "mid", "level", "staff", "principal",
        "lead", "associate", "entry", "graduate", "grad", "new",
        "i", "ii", "iii", "iv", "v", "1", "2", "3", "4"
    )

    private val roleNouns = setOf(
        "engineer", "developer", "programmer", "architect", "analyst",
        "scientist", "manager", "director", "designer", "researcher",
        "consultant", "specialist", "lead", "administrator", "coordinator"
    )

    private val guardKeywords = setOf(
        "intern", "internship", "manager", "director", "vp", "vice",
        "head", "recruiter", "recruiting", "sales", "marketing"
    )

    private val nonWordRegex = Regex("[^a-z0-9+.#]+")
    private val usStateSuffixRegex = Regex(
        "(?:,\\s*|\\s+-\\s+)(al|ak|az|ar|ca|co|ct|de|fl|ga|hi|id|il|in|ia|ks|ky|la|me|md|ma|mi|mn|ms|mo|mt|ne|nv|nh|nj|nm|ny|nc|nd|oh|ok|or|pa|ri|sc|sd|tn|tx|ut|vt|va|wa|wv|wi|wy)\\b"
    )

    private val countryExclusiveMarkers: Map<TargetCountry, List<String>> = mapOf(
        TargetCountry.UNITED_STATES to listOf(
            "united states", "usa", "u.s.", "remote - us", "us-remote", "us remote",
            "new york", "san francisco", "seattle", "austin", "boston", "chicago",
            "los angeles", "denver", "atlanta", "miami", "san jose", "palo alto",
            "mountain view", "menlo park", "california", "texas", "washington, dc",
            "americas", "north america"
        ),
        TargetCountry.UNITED_KINGDOM to listOf(
            "united kingdom", "great britain", "england", "scotland", "wales",
            "northern ireland", "london", "manchester", "edinburgh", "birmingham",
            "bristol", "oxford", "belfast", "remote - uk", "uk remote", "(uk)"
        ),
        TargetCountry.CANADA to listOf(
            "canada", "toronto", "vancouver", "montreal", "montréal", "ottawa",
            "calgary", "waterloo", "edmonton", "ontario", "quebec", "british columbia",
            "alberta", "remote - ca", "remote - canada"
        ),
        TargetCountry.INDIA to listOf(
            "india", "bengaluru", "bangalore", "hyderabad", "mumbai", "pune",
            "new delhi", "delhi", "gurgaon", "gurugram", "noida", "chennai",
            "kolkata", "ahmedabad", "jaipur", "kochi", "chandigarh", "indore",
            "coimbatore", "thane", "mohali", "trivandrum", "thiruvananthapuram",
            "nagpur", "vadodara", "bhubaneswar"
        ),
        TargetCountry.GERMANY to listOf(
            "germany", "deutschland", "berlin", "munich", "münchen", "hamburg",
            "frankfurt", "cologne", "köln", "stuttgart", "düsseldorf"
        ),
        TargetCountry.IRELAND to listOf("ireland", "dublin", "cork", "galway", "limerick"),
        TargetCountry.NETHERLANDS to listOf(
            "netherlands", "nederland", "amsterdam", "rotterdam", "utrecht", "eindhoven", "the hague"
        ),
        TargetCountry.FRANCE to listOf("france", "paris", "lyon", "marseille", "toulouse", "nice", "bordeaux"),
        TargetCountry.AUSTRALIA to listOf("australia", "sydney", "melbourne", "brisbane", "perth", "adelaide", "canberra"),
        TargetCountry.SINGAPORE to listOf("singapore"),
        TargetCountry.UAE to listOf("united arab emirates", "uae", "dubai", "abu dhabi"),
        TargetCountry.SWITZERLAND to listOf("switzerland", "schweiz", "suisse", "zurich", "zürich", "geneva", "genève", "basel", "bern"),
        TargetCountry.SWEDEN to listOf("sweden", "sverige", "stockholm", "gothenburg", "malmö"),
        TargetCountry.SPAIN to listOf("spain", "españa", "madrid", "barcelona", "valencia"),
        TargetCountry.POLAND to listOf("poland", "polska", "warsaw", "warszawa", "krakow", "kraków", "wroclaw", "gdansk"),
        TargetCountry.JAPAN to listOf("japan", "tokyo", "osaka", "yokohama"),
        TargetCountry.BRAZIL to listOf("brazil", "brasil", "são paulo", "sao paulo", "rio de janeiro")
    )

    fun matchesTargetRoles(
        title: String,
        department: String,
        targetRoles: List<String>
    ): Boolean {
        val cleanRoles = targetRoles.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanRoles.isEmpty()) return true

        val normalizedTitle = title.lowercase().trim()
        val titleTokens = tokenize(normalizedTitle).toSet()
        val combinedTokens = tokenize("$normalizedTitle ${department.lowercase()}").toSet()

        return cleanRoles.any { role ->
            matchesSingleRole(normalizedTitle, titleTokens, combinedTokens, role.lowercase())
        }
    }

    private fun matchesSingleRole(
        normalizedTitle: String,
        titleTokens: Set<String>,
        combinedTokens: Set<String>,
        roleQuery: String
    ): Boolean {
        if (normalizedTitle.contains(roleQuery)) return true

        val rawTokens = tokenize(roleQuery)
        if (rawTokens.isEmpty()) return false

        // Keep guard tokens exact so IC Engineer targets don't match Manager/Intern/Sales roles
        for (guard in guardKeywords) {
            if (guard in titleTokens && guard !in rawTokens) {
                return false
            }
        }

        val coreTokens = rawTokens.filterNot { it in levelModifiers }
            .ifEmpty { rawTokens }

        val roleToken = coreTokens.firstOrNull { it in roleNouns }
        val domainTokens = coreTokens.filterNot { it == roleToken }

        val roleOk = roleToken == null || hasRoleEquivalent(titleTokens, roleToken)
        if (!roleOk) return false

        if (domainTokens.isEmpty()) {
            return hasRoleEquivalent(titleTokens, coreTokens.first())
        }

        val requiredMatches = if (domainTokens.size >= 3) domainTokens.size - 1 else domainTokens.size
        var matchedCount = 0
        for (token in domainTokens) {
            if (hasDomainToken(titleTokens, combinedTokens, token)) {
                matchedCount++
            }
        }
        return matchedCount >= requiredMatches
    }

    private fun hasRoleEquivalent(titleTokens: Set<String>, roleToken: String): Boolean {
        if (roleToken in titleTokens) return true
        return when (roleToken) {
            "engineer" -> "developer" in titleTokens || "swe" in titleTokens || "engineering" in titleTokens
            "developer" -> "engineer" in titleTokens || "swe" in titleTokens
            else -> false
        }
    }

    private fun hasDomainToken(
        titleTokens: Set<String>,
        combinedTokens: Set<String>,
        token: String
    ): Boolean {
        if (token in titleTokens) return true
        if (token == "mobile" && ("android" in titleTokens || "ios" in titleTokens)) return true
        if (token == "fullstack" && ("full" in titleTokens && "stack" in titleTokens)) return true
        if (token == "backend" && ("back" in titleTokens && "end" in titleTokens)) return true
        if (token == "frontend" && ("front" in titleTokens && "end" in titleTokens)) return true
        // Allow department only as secondary confirmation if it's a long discipline token
        if (token.length >= 5 && token in combinedTokens && titleTokens.any { it in roleNouns }) {
            return true
        }
        return false
    }

    private fun tokenize(text: String): List<String> =
        text.split(nonWordRegex).filter { it.isNotBlank() }

    fun matchesTargetCountry(
        location: String,
        country: TargetCountry,
        includeRemote: Boolean
    ): Boolean {
        if (country == TargetCountry.WORLDWIDE) return true

        val loc = location.lowercase().trim()
        if (loc.isBlank()) return includeRemote

        val explicitlyMatchesSelected = matchesCountryMarkers(loc, country)
        if (explicitlyMatchesSelected) return true

        val isRemote = loc.contains("remote") ||
            loc.contains("work from home") ||
            loc.contains("wfh") ||
            loc.contains("anywhere") ||
            loc.contains("distributed") ||
            loc.contains("worldwide") ||
            loc.contains("flexible")

        if (!isRemote || !includeRemote) {
            return false
        }

        // If location says e.g. "Remote - US" and the user picked UK, reject US-pinned remote roles.
        val pinnedToOtherCountry = TargetCountry.entries.any { other ->
            other != TargetCountry.WORLDWIDE &&
                other != country &&
                matchesCountryMarkers(loc, other)
        }
        return !pinnedToOtherCountry
    }

    private fun matchesCountryMarkers(loc: String, country: TargetCountry): Boolean {
        val markers = countryExclusiveMarkers[country].orEmpty()
        if (markers.any { marker -> loc.contains(marker) }) return true

        return when (country) {
            TargetCountry.UNITED_STATES ->
                usStateSuffixRegex.containsMatchIn(loc) ||
                    Regex("(?:^|[,\\s(/])us(?:$|[,\\s)/-])").containsMatchIn(loc)
            TargetCountry.UNITED_KINGDOM ->
                Regex("(?:^|[,\\s(/])uk(?:$|[,\\s)/-])").containsMatchIn(loc) ||
                    loc.contains("cambridge, uk")
            TargetCountry.CANADA ->
                loc.contains(", can")
            else -> false
        }
    }
}
