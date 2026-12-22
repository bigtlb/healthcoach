package com.lbthomas.healthcoach.core.sync.p2p

/**
 * An operating-system mDNS tool that can advertise a service on the app's behalf.
 *
 * Handing registration to the system's mDNS daemon avoids the problems of sending raw
 * multicast from the JVM:
 * - **Linux** (`avahi-publish`, via D-Bus to the Avahi daemon): systemd-resolved conflicts on
 *   port 5353 and Flatpak sandboxes silently dropping multicast.
 * - **macOS** (`dns-sd`, via mDNSResponder): the Local Network privacy permission. macOS
 *   checks it against the app that launched the JVM (an IDE or terminal, for example), and
 *   when it is missing every multicast send fails with `NoRouteToHostException`.
 *   mDNSResponder is a system service, so registrations made through it are not affected.
 */
internal enum class NativeMdnsPublisher(
    val toolName: String,
    private val osNameFragment: String,
    private val candidatePaths: List<String>,
) {
    AVAHI(
        toolName = "avahi-publish",
        osNameFragment = "linux",
        // /usr/bin for standard DEB/RPM installs, /bin on some distributions.
        candidatePaths = listOf("/usr/bin/avahi-publish", "/bin/avahi-publish"),
    ),
    DNS_SD(
        toolName = "dns-sd",
        osNameFragment = "mac",
        // Part of every macOS install.
        candidatePaths = listOf("/usr/bin/dns-sd"),
    ),
    ;

    /**
     * Builds the command that registers the service and keeps it registered until the
     * process is stopped. [serviceType] has no `.local.` suffix, for example `_x._tcp`.
     */
    fun command(
        executable: String,
        serviceName: String,
        serviceType: String,
        port: Int,
        txtRecords: List<String>,
    ): List<String> = when (this) {
        AVAHI -> listOf(executable, "-s", serviceName, serviceType, port.toString()) + txtRecords
        DNS_SD -> listOf(executable, "-R", serviceName, serviceType, "local", port.toString()) + txtRecords
    }

    /** True when [outputLine] is the tool reporting that the service is registered on the network. */
    fun isRegistrationConfirmed(outputLine: String): Boolean = when (this) {
        AVAHI -> outputLine.contains("Established under name")
        DNS_SD -> outputLine.contains("Name now registered and active")
    }

    companion object {
        /**
         * Returns the publisher for this OS and the path of its executable, or null when the OS
         * has none or the tool is not installed (JmDNS is used then).
         */
        fun detect(
            osName: String,
            fileExists: (String) -> Boolean,
        ): Pair<NativeMdnsPublisher, String>? {
            val os = osName.lowercase()
            val publisher = entries.firstOrNull { os.contains(it.osNameFragment) } ?: return null
            val path = publisher.candidatePaths.firstOrNull(fileExists) ?: return null
            return publisher to path
        }
    }
}
