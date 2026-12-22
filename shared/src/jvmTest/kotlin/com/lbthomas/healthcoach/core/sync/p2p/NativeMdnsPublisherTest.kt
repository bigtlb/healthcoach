package com.lbthomas.healthcoach.core.sync.p2p

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeMdnsPublisherTest {

    private val txt = listOf("instanceId=abc", "deviceName=HealthCoach on My Mac", "port=8765")

    @Test
    fun detectsDnsSdOnMacOs() {
        val detected = NativeMdnsPublisher.detect("Mac OS X") { it == "/usr/bin/dns-sd" }
        assertEquals(NativeMdnsPublisher.DNS_SD to "/usr/bin/dns-sd", detected)
    }

    @Test
    fun detectsAvahiOnLinuxInEitherLocation() {
        assertEquals(
            NativeMdnsPublisher.AVAHI to "/usr/bin/avahi-publish",
            NativeMdnsPublisher.detect("Linux") { it == "/usr/bin/avahi-publish" },
        )
        assertEquals(
            NativeMdnsPublisher.AVAHI to "/bin/avahi-publish",
            NativeMdnsPublisher.detect("Linux") { it == "/bin/avahi-publish" },
        )
    }

    @Test
    fun returnsNullWhenToolMissingOrOsUnsupported() {
        assertNull(NativeMdnsPublisher.detect("Mac OS X") { false })
        assertNull(NativeMdnsPublisher.detect("Linux") { false })
        assertNull(NativeMdnsPublisher.detect("Windows 11") { true })
    }

    @Test
    fun buildsDnsSdRegisterCommand() {
        val command = NativeMdnsPublisher.DNS_SD.command(
            "/usr/bin/dns-sd", "HealthCoach synch - abc", "_healthcoach-sync._tcp", 8765, txt,
        )
        assertEquals(
            listOf("/usr/bin/dns-sd", "-R", "HealthCoach synch - abc", "_healthcoach-sync._tcp", "local", "8765") + txt,
            command,
        )
    }

    @Test
    fun buildsAvahiPublishCommand() {
        val command = NativeMdnsPublisher.AVAHI.command(
            "/usr/bin/avahi-publish", "HealthCoach synch - abc", "_healthcoach-sync._tcp", 8765, txt,
        )
        assertEquals(
            listOf("/usr/bin/avahi-publish", "-s", "HealthCoach synch - abc", "_healthcoach-sync._tcp", "8765") + txt,
            command,
        )
    }

    @Test
    fun recognizesRegistrationConfirmations() {
        // Real output lines from each tool
        assertTrue(
            NativeMdnsPublisher.DNS_SD.isRegistrationConfirmed(
                "16:45:11.905  Got a reply for service HealthCoach synch - abc._healthcoach-sync._tcp.local.: " +
                    "Name now registered and active",
            ),
        )
        assertFalse(NativeMdnsPublisher.DNS_SD.isRegistrationConfirmed("16:45:11.233  ...STARTING..."))
        assertTrue(NativeMdnsPublisher.AVAHI.isRegistrationConfirmed("Established under name 'HealthCoach synch - abc'"))
        assertFalse(NativeMdnsPublisher.AVAHI.isRegistrationConfirmed("Got SIGTERM, quitting."))
    }
}
