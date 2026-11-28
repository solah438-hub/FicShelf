package com.eclipsevault.ficshelf.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    @Test fun comparesNumericComponents() {
        assertTrue(checkNotNull(ReleaseVersion.parse("v1.10.0")) > checkNotNull(ReleaseVersion.parse("1.9.9")))
        assertTrue(checkNotNull(ReleaseVersion.parse("2.0.0")) > checkNotNull(ReleaseVersion.parse("1.99.99")))
    }

    @Test fun ignoresVPrefixAndBuildMetadata() {
        assertEquals(ReleaseVersion.parse("v1.2.3+release.9"), ReleaseVersion(1, 2, 3))
    }

    @Test fun rejectsPrereleasesAndMalformedOrOverflowedVersions() {
        listOf("v1.0.0-rc.1", "1.0", "01.2.3", "1.2.3+x..x", "99999999999999999999.0.0").forEach {
            assertNull(it, ReleaseVersion.parse(it))
        }
    }
}
