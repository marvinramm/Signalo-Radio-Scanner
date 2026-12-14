package app.signalo.parser

/** Assigned numbers from the Bluetooth SIG (a selection of the most common ones). */
object BleNames {

    fun adType(type: Int): String = when (type) {
        0x01 -> "Flags"
        0x02 -> "16-bit UUIDs (incomplete)"
        0x03 -> "16-bit UUIDs (complete)"
        0x04 -> "32-bit UUIDs (incomplete)"
        0x05 -> "32-bit UUIDs (complete)"
        0x06 -> "128-bit UUIDs (incomplete)"
        0x07 -> "128-bit UUIDs (complete)"
        0x08 -> "Shortened name"
        0x09 -> "Complete name"
        0x0A -> "TX power level"
        0x0D -> "Class of device"
        0x10 -> "Device ID"
        0x12 -> "Peripheral connection interval"
        0x14 -> "16-bit service solicitation"
        0x15 -> "128-bit service solicitation"
        0x16 -> "Service data (16-bit)"
        0x17 -> "Public target address"
        0x18 -> "Random target address"
        0x19 -> "Appearance"
        0x1A -> "Advertising interval"
        0x1B -> "LE Bluetooth device address"
        0x1C -> "LE role"
        0x20 -> "Service data (32-bit)"
        0x21 -> "Service data (128-bit)"
        0x24 -> "URI"
        0x27 -> "LE supported features"
        0x2C -> "Broadcast name"
        0x2E -> "Resolvable set identifier"
        0x30 -> "Broadcast name"
        0xFF -> "Manufacturer specific data"
        else -> "AD type 0x%02X".format(type)
    }

    fun flags(flags: Int): String = buildList {
        if (flags and 0x01 != 0) add("LE Limited Discoverable")
        if (flags and 0x02 != 0) add("LE General Discoverable")
        if (flags and 0x04 != 0) add("BR/EDR not supported")
        if (flags and 0x08 != 0) add("LE + BR/EDR (controller)")
        if (flags and 0x10 != 0) add("LE + BR/EDR (host)")
    }.joinToString(", ").ifEmpty { "–" }

    private val COMPANIES = mapOf(
        0x0000 to "Ericsson", 0x0001 to "Nokia", 0x0002 to "Intel", 0x0003 to "IBM", 0x0004 to "Toshiba",
        0x0006 to "Microsoft", 0x000A to "Qualcomm (CSR)", 0x000D to "Texas Instruments", 0x000F to "Broadcom",
        0x001D to "Qualcomm", 0x0030 to "STMicroelectronics", 0x004C to "Apple", 0x0057 to "Harman",
        0x0059 to "Nordic Semiconductor", 0x005D to "Realtek", 0x0075 to "Samsung", 0x0078 to "Nike",
        0x0087 to "Garmin", 0x009E to "Bose", 0x00C4 to "LG Electronics", 0x00D2 to "Dialog Semiconductor",
        0x00E0 to "Google", 0x010F to "HiSilicon", 0x012D to "Sony", 0x0131 to "Cypress",
        0x0157 to "Huami (Amazfit)", 0x0171 to "Amazon", 0x01DA to "Logitech", 0x0217 to "Fitbit",
        0x027D to "Huawei", 0x02E5 to "Espressif", 0x0301 to "Sennheiser", 0x038F to "Xiaomi",
        0x0499 to "Ruuvi", 0x04F7 to "Polar", 0x058E to "Meta", 0x05A7 to "Sonos", 0x0600 to "OnePlus",
        0x067C to "Tile", 0x072F to "OPPO", 0x0822 to "Govee",
    )

    fun company(id: Int): String? = COMPANIES[id]

    fun companyLabel(id: Int): String = (COMPANIES[id] ?: "Unknown") + " (0x%04X)".format(id)

    private val SERVICES16 = mapOf(
        0x1800 to "Generic Access", 0x1801 to "Generic Attribute", 0x1802 to "Immediate Alert",
        0x1803 to "Link Loss", 0x1804 to "Tx Power", 0x1805 to "Current Time", 0x1809 to "Health Thermometer",
        0x180A to "Device Information", 0x180D to "Heart Rate", 0x180F to "Battery", 0x1810 to "Blood Pressure",
        0x1812 to "Human Interface Device", 0x1814 to "Running Speed and Cadence", 0x1816 to "Cycling Speed and Cadence",
        0x1818 to "Cycling Power", 0x1819 to "Location and Navigation", 0x181A to "Environmental Sensing",
        0x181C to "User Data", 0x181D to "Weight Scale", 0x1822 to "Pulse Oximeter", 0x1826 to "Fitness Machine",
        0x183B to "Binary Sensor", 0x1844 to "Volume Control", 0x184E to "Audio Stream Control (LE Audio)",
        0x1850 to "Published Audio Capabilities", 0x1852 to "Broadcast Audio Announcement",
        0x1853 to "Common Audio", 0x1856 to "Public Broadcast Announcement",
        0xFCF1 to "Google", 0xFD5A to "Samsung SmartTag", 0xFD6F to "Exposure Notification",
        0xFD44 to "Apple (Find My accessory)", 0xFE2C to "Google Fast Pair", 0xFE33 to "Chipolo",
        0xFE9F to "Google", 0xFEAA to "Eddystone / Google Find My", 0xFEBE to "Bose", 0xFEEC to "Tile",
        0xFEED to "Tile", 0xFE95 to "Xiaomi", 0xFE07 to "Sonos", 0xFE8F to "CSR", 0xFEE0 to "Anhui Huami",
        0xFE59 to "Nordic DFU", 0xFE78 to "HP", 0xFEF3 to "Google", 0xFE03 to "Amazon", 0xFDF0 to "Google",
        0xFE0F to "Signify (Philips Hue)", 0xFE9A to "Estimote", 0xFEB9 to "LG Electronics", 0xFE24 to "August Home",
        0xFD82 to "Sony", 0xFE26 to "Google", 0xFD84 to "Tile",
    )

    fun service16(uuid: Int): String? = SERVICES16[uuid]

    fun service16Label(uuid: Int): String = "0x%04X".format(uuid) + (SERVICES16[uuid]?.let { " $it" } ?: "")

    fun appearance(value: Int): String {
        val category = value shr 6
        val name = when (category) {
            0 -> "Unknown"
            1 -> "Phone"
            2 -> "Computer"
            3 -> "Watch"
            4 -> "Clock"
            5 -> "Display"
            6 -> "Remote control"
            7 -> "Eyeglasses"
            8 -> "Tag"
            9 -> "Keyring"
            10 -> "Media player"
            11 -> "Barcode scanner"
            12 -> "Thermometer"
            13 -> "Heart rate sensor"
            14 -> "Blood pressure"
            15 -> "Human interface device"
            16 -> "Glucose meter"
            17 -> "Running/walking sensor"
            18 -> "Cycling sensor"
            49 -> "Pulse oximeter"
            50 -> "Weight scale"
            81 -> "Outdoor sports activity"
            else -> "Category $category"
        }
        return "$name (0x%04X)".format(value)
    }

    /** Major class names of Bluetooth Classic devices (Class of Device). */
    fun classicMajor(major: Int): String = when (major) {
        0x0000 -> "Miscellaneous"
        0x0100 -> "Computer"
        0x0200 -> "Phone"
        0x0300 -> "Network access point"
        0x0400 -> "Audio/video"
        0x0500 -> "Peripheral (keyboard/mouse)"
        0x0600 -> "Imaging (printer/camera)"
        0x0700 -> "Wearable"
        0x0800 -> "Toy"
        0x0900 -> "Health"
        else -> "Uncategorised"
    }
}
