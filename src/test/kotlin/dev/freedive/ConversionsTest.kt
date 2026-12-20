package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConversionsTest {
    @Test fun selectedQuantitiesGetAnExplicitCounterpartOnlyInTheSelectionMenu() {
        for ((quantity, target) in listOf(
            "5 miles" to "km", "5公里" to "mi", "３公里" to "mi", "72\u202f°F" to "°C",
            "6 ft" to "m", "2米" to "ft",
            "1 in" to "cm", "10厘米" to "in", "5 pounds" to "kg", "2公斤" to "lb",
            "60 mph" to "km/h", "90 km/h" to "mph", "72°F" to "°C", "0摄氏度" to "°F"
        )) {
            val expected = requireNotNull(convertUnits("$quantity to $target"))
            assertEquals(quantity, expected, convertSelectedUnits(quantity))
            assertNull(quantity, convertUnits(quantity))
        }
        assertEquals("5 mi = 8046.72 m", convertSelectedUnits("5 miles to m"))
        for (invalid in listOf("5", "5 gallons", "5 miles then open Camera", "2 kg or 4 kg", "-1 kg")) {
            assertNull(invalid, convertSelectedUnits(invalid))
        }
    }

    private fun answer(expected: String, vararg requests: String) {
        for (request in requests) assertEquals(request, expected, convertUnits(request))
    }

    @Test fun usesInternationalLengthUnitsAndFlagsRounding() {
        answer("5 mi = 8.04672 km", "Convert 5 miles to km", "请把5英里换算成公里")
        answer("10 km ≈ 6.21371 mi", "10 km in miles", "What is 10 kilometres in miles?")
        answer("5 km ≈ 3.10686 mi", "把5公里换成英里", "5千米等于多少英里？")
        answer("1 in = 2.54 cm", "1 in to cm", "1 inch in centimetres")
        answer("1 yd = 3 ft", "1 yard in feet")
        answer("0.5 m = 500 mm", ".5 m in mm")
    }

    @Test fun acceptsFullWidthNumbersWithoutFoldingUnitSymbols() {
        answer("1.5 h = 90 min", "１．５小时等于多少分钟？", "1．５小时转分钟")
        answer("3 km = 3000 m", "３公里转米")
        answer("-40 °C = -40 °F", "－４０℃转℉")
        answer("5 ft 8 in = 172.72 cm", "５英尺８英寸转厘米")
        answer("1000 ft² = 92.90304 m²", "１０００ ft² to m²")
        answer("1 GB = 8 Gb", "＋１ GB to Gb")
        for (input in listOf(
            "１０²米转厘米", "２ m² to m³", "１ ML to L", "１ ｋｍ to m",
            "１．２．３米转厘米", "－１小时转分钟", "１小时转分钟并发送"
        )) assertNull(input, convertUnits(input))
    }

    @Test fun combinesFeetAndInchesAndCarriesRoundedInches() {
        answer("5 ft 8 in = 172.72 cm", "5 ft 8 in to cm", "5'8\" to cm", "5英尺8英寸转厘米")
        answer("5 ft 8.5 in = 173.99 cm", "5 feet 8.5 inches in centimeters")
        answer("175 cm ≈ 5 ft 8.9 in", "175 cm to feet and inches", "175厘米换成英尺和英寸")
        answer("182.88 cm = 6 ft 0 in", "182.88 cm to ft in")
        answer("71.999 in ≈ 6 ft 0 in", "71.999 inches to feet and inches")
    }

    @Test fun avoidsDoubleRoundingAcrossFootBoundaries() {
        answer("30.467299 cm ≈ 0 ft 11.99 in", "30.467299 cm to feet and inches")
        answer("30.4673 cm ≈ 1 ft 0 in", "30.4673 cm to feet and inches")
    }

    @Test fun convertsSquareUnitsAndLandAreas() {
        answer("1000 ft² = 92.90304 m²", "1000 sq ft to m²", "1000ft² in m2", "1000平方英尺转平方米")
        answer("1 m² ≈ 10.7639 ft²", "1 square metre in square feet", "1平米换成平方英尺")
        answer("1 ft² = 144 in²", "1 square foot to sq in", "1ft2 in in2")
        answer("1 in² = 6.4516 cm²", "1 sq in to sq cm", "1 sq. in. in sq. cm.", "1平方英寸转平方厘米")
        answer("1 yd² = 9 ft²", "1 square yard in sqft", "1平方码转平方英尺")
        answer("1 cm² = 100 mm²", "1 cm^2 to mm^2", "1平方厘米转平方毫米")
        answer("1 acre = 4046.8564224 m²", "Convert 1 acre to square meters", "1英亩等于多少平方米？")
        answer("1 mi² = 640 acre", "1 sq mi to acres", "1平方英里转英亩")
        answer("2.5 km² = 250 ha", "2.5km² to hectares", "请把2.5平方公里换算成公顷")
        answer("0.000000001 km² = 1000 mm²", ".000000001 km2 to mm²")
        answer("1 ha = 10000 m²", "1 hectare to sq m", "1公顷转平方米")
    }

    @Test fun convertsFixedDurationsFromMillisecondsToWeeks() {
        answer("1500 ms = 1.5 s", "1500 milliseconds to seconds", "1500毫秒转秒")
        answer("1.5 h = 90 min", "Convert 1.5 hours to minutes", "1.5小时等于多少分钟？")
        answer("90 min = 5400 s", "90 mins to sec", "90分钟换成秒钟")
        answer("48 h = 2 d", "48 hrs in days", "48小时转天")
        answer("1 wk = 7 d", "1 week to days", "1周转天", "1星期转天")
        answer("0.5 wk = 302400000 ms", ".5 wk in ms", "0.5周换算为毫秒")
        answer("0.001 ms = 0.000001 s", "0.001 ms in s", "0.001毫秒转秒")
        answer("1 s ≈ 0.0166667 min", "1 second to min", "1秒转分钟")
        answer("1 m = 100 cm", "1 m to cm")
    }

    @Test fun rejectsAmbiguousCalendarAndCompoundMeasures() {
        for (input in listOf(
            "1 m to seconds", "60 s to m", "1 mo to days", "2 months to weeks", "1 year to days",
            "1个月转天", "1年转小时", "1 Ms to s", "1 ms to MS", "1 Mm² to m²", "1 MM2 to m2",
            "1 sq Mm to sq m", "1 ha to km", "1 ft² in ft in", "1 m² to m³", "1 h to m/s",
            "1 h 30 min to seconds", "1小时30分钟转秒", "5 ft 8 in² to m²", "-1 hr to min",
            "2 acres in ha and open maps", "1 d in hrs to seconds", "1小时转分钟并发送"
        )) assertNull(input, convertUnits(input))
    }

    @Test fun respectsAbsoluteZeroAndOffsets() {
        answer("72 °F ≈ 22.2222 °C", "72 F to C", "72华氏度转摄氏度", "72 °F in Celsius")
        answer("-40 °C = -40 °F", "-40 Celsius to Fahrenheit")
        answer("0 °C = 273.15 K", "-0 ℃ to K")
        answer("0 K = -459.67 °F", "0 kelvin to °F")
        answer("-273.15 °C = 0 K", "-273.15°C in kelvin")
        answer("-459.67 °F = 0 K", "-459.67°F to K")
        answer("32.000001 °F ≈ 0.000000555556 °C", "32.000001F to C")
    }

    @Test fun keepsLiquidMeasuresDistinctFromMass() {
        answer("1 L = 1000 mL", "1 litre to ml", "1升转毫升")
        answer("1 m³ = 1000 L", "1立方米转升")
        answer("1 cm³ = 1 mL", "1 cc in ml")
        answer("1 US qt = 2 US pt", "1 US quart to US pints")
        answer("1 imp qt = 2 imp pt", "1 imperial quart in UK pints")
        answer("1 US gal = 3.785411784 L", "1 US gallon in liters", "1美制加仑转升")
        answer("1 imp gal = 4.54609 L", "1 imperial gallon to L", "1英制加仑换成升")
        answer("1 US cup = 8 US fl oz", "1 us cup to us fluid ounces")
        answer("1 imp gal = 160 imp fl oz", "1 UK gallon in imperial fluid ounces")
        answer("1 lb = 453.59237 g", "1 pound to grams", "1磅换算成克")
        answer("16 oz = 1 lb", "16 ounces in pounds")
        answer("1 t = 1000 kg", "1 tonne in kg")
        answer("1 st = 14 lb", "1 stone in pounds")
        answer("1 kg ≈ 2.20462 lb", "1公斤转磅")
    }

    @Test fun handlesSpeedAndUnambiguousStorageSymbols() {
        answer("60 mph = 96.56064 km/h", "60 mph to km/h", "60英里每小时转公里每小时")
        answer("36 km/h = 10 m/s", "36 kph to m/s", "36公里/小时换成米/秒")
        answer("1 GB = 1000 MB", "1 GB to MB", "1吉字节转兆字节")
        answer("1 GiB = 1024 MiB", "1GiB in MiB")
        answer("1 TiB = 1099511627776 B", "1 tebibyte to bytes")
        answer("8 bit = 1 B", "8 bits to bytes", "8比特转字节")
        answer("8 kbit = 1 kB", "8 kilobits in KB")
        answer("1 Tb = 125 GB", "1 terabit to GB")
        answer("1 Mb = 0.125 MB", "1 Mb in MB")
        answer("1 B ≈ 0.000000000931323 GiB", "1 byte to GiB")
    }

    @Test fun respectsCaseSensitivePrefixes() {
        assertNull(convertUnits("1 ML to L"))
        assertNull(convertUnits("1 Mg to g"))
        answer("1 mL = 0.001 L", "1 mL to L")
        answer("1 mg = 0.001 g", "1 mg in g")
        answer("1 GB = 8 Gb", "1 GB in Gb")
    }

    @Test fun rejectsUnsupportedAmbiguousAndChainedRequests() {
        for (input in listOf(
            "", "km to m", "convert 3", "go 5 miles to km", "don't convert 1 m to km",
            "1.2.3 km to m", "1e8 kg to g", "1,500 cm to ft", "NaN F to C",
            "-1 K to C", "-273.15001C to F", "-459.68F to K", "-1 kg to g",
            "5 ft 12 in to m", "5 ft -1 in to cm", "5.5 ft 1 in to cm", "5 ft 8 kg to g",
            "1 gallon to L", "3 cups in ml", "1 fluid ounce to ml", "1 斤转克", "1 gb to MB",
            "3 kg to cm", "1 oz to mL", "10MB to mph", "1m to s", "1kg to ft in",
            "2 km to miles then open maps", "1米转厘米并发送", "1米转厘米转公里",
            "1 km\nto m", "1 km to m\u0000", "1 m to кm", "9".repeat(200) + " kg to lb"
        )) assertNull(input, convertUnits(input))
    }
}
