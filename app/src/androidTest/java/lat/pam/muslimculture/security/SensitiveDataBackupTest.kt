package lat.pam.muslimculture.security

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import lat.pam.muslimculture.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class SensitiveDataBackupTest {

    private val context =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext

    private val protectedDomains = setOf(
        "root",
        "file",
        "database",
        "sharedpref",
        "external",
        "device_root",
        "device_file",
        "device_database",
        "device_sharedpref"
    )

    // ==================================================
    // TEST 1: ANDROID MANIFEST
    // ==================================================

    @Test
    fun automaticBackupIsDisabled() {

        val flags = context.applicationInfo.flags

        val backupAllowed =
            flags and ApplicationInfo.FLAG_ALLOW_BACKUP

        assertEquals(
            "Application must not allow automatic backup",
            0,
            backupAllowed
        )
    }

    @Test
    fun backgroundLocationPermissionIsNotRequested() {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )

        assertFalse(
            "App must not request background location",
            packageInfo.requestedPermissions.orEmpty().contains(
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            )
        )
    }

    // ==================================================
    // TEST 2: ANDROID 11 AND LOWER
    // ==================================================

    @Test
    fun legacyBackupExcludesAllProtectedDomains() {

        val rules = readRules(
            resourceId = R.xml.backup_rules,
            expectedRoot = "full-backup-content",
            modern = false
        )

        assertEquals(
            setOf("legacy"),
            rules.keys
        )

        assertEquals(
            protectedDomains,
            rules.getValue("legacy")
        )
    }

    // ==================================================
    // TEST 3: ANDROID 12+ CLOUD BACKUP
    // ==================================================

    @Test
    fun cloudBackupExcludesAllProtectedDomains() {

        val rules = readModernRules()

        assertEquals(
            protectedDomains,
            rules.getValue("cloud-backup")
        )
    }

    // ==================================================
    // TEST 4: DEVICE-TO-DEVICE TRANSFER
    // ==================================================

    @Test
    fun deviceTransferExcludesAllProtectedDomains() {

        val rules = readModernRules()

        assertEquals(
            protectedDomains,
            rules.getValue("device-transfer")
        )
    }

    // ==================================================
    // MODERN BACKUP RULES
    // ==================================================

    private fun readModernRules():
            Map<String, Set<String>> {

        val rules = readRules(
            resourceId = R.xml.data_extraction_rules,
            expectedRoot = "data-extraction-rules",
            modern = true
        )

        assertEquals(
            setOf(
                "cloud-backup",
                "device-transfer"
            ),
            rules.keys
        )

        return rules
    }

    // ==================================================
    // XML RESOURCE PARSER
    // ==================================================

    private fun readRules(
        resourceId: Int,
        expectedRoot: String,
        modern: Boolean
    ): Map<String, Set<String>> {

        val parser = context.resources.getXml(resourceId)

        val groups =
            linkedMapOf<String, MutableSet<String>>()

        var currentSection: String? = null
        var rootFound = false

        try {

            var event = parser.eventType

            while (event != XmlPullParser.END_DOCUMENT) {

                when (event) {

                    XmlPullParser.START_TAG -> {

                        when (parser.depth) {

                            1 -> {

                                assertEquals(
                                    expectedRoot,
                                    parser.name
                                )

                                rootFound = true

                                if (!modern) {

                                    groups["legacy"] =
                                        mutableSetOf()
                                }
                            }

                            2 -> {

                                if (modern) {

                                    val section =
                                        parser.name

                                    assertTrue(
                                        "Unexpected backup section: $section",
                                        section == "cloud-backup" ||
                                                section == "device-transfer"
                                    )

                                    assertTrue(
                                        "Duplicate backup section: $section",
                                        !groups.containsKey(section)
                                    )

                                    currentSection = section

                                    groups[section] =
                                        mutableSetOf()

                                } else {

                                    readExclusion(
                                        parser = parser,
                                        domains = groups.getValue(
                                            "legacy"
                                        )
                                    )
                                }
                            }

                            3 -> {

                                assertTrue(
                                    "Unexpected nested rule",
                                    modern
                                )

                                val section = requireNotNull(
                                    currentSection
                                )

                                readExclusion(
                                    parser = parser,
                                    domains = groups.getValue(
                                        section
                                    )
                                )
                            }

                            else -> {

                                fail(
                                    "Unexpected XML structure"
                                )
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {

                        if (modern && parser.depth == 2) {
                            currentSection = null
                        }
                    }
                }

                event = parser.next()
            }

        } finally {

            parser.close()
        }

        assertTrue(
            "Backup XML root was not found",
            rootFound
        )

        return groups
    }

    // ==================================================
    // VALIDATE EXCLUSION RULE
    // ==================================================

    private fun readExclusion(
        parser: XmlPullParser,
        domains: MutableSet<String>
    ) {

        assertEquals(
            "Only exclusion rules are permitted",
            "exclude",
            parser.name
        )

        val domain = requireNotNull(
            parser.getAttributeValue(
                null,
                "domain"
            )
        )

        val path = parser.getAttributeValue(
            null,
            "path"
        )

        assertTrue(
            "Unknown domain: $domain",
            domain in protectedDomains
        )

        assertEquals(
            "Entire domain must be excluded: $domain",
            ".",
            path
        )

        assertTrue(
            "Duplicate exclusion: $domain",
            domains.add(domain)
        )
    }
}
