package com.rangevault.domain

import com.rangevault.model.AmmoBucket
import com.rangevault.model.AmmoCategory
import com.rangevault.model.AmmoPurchase
import com.rangevault.model.FirearmEntry
import com.rangevault.model.Session
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AmmoInventoryTest {

    @Test
    fun parsesSyntheticBoxLabelsAcrossCalibersAndCategories() {
        val cases = listOf(
            Triple("MAGTECH 9mm Luger 115 GR FMJ 50 Cartridges", "9mm", AmmoCategory.PRACTICE to 50),
            Triple("REMINGTON UMC 9mm Luger 147 GR FMJ 990 fps 50 Rounds", "9mm", AmmoCategory.SUBSONIC to 50),
            Triple("HORNADY Critical Duty +P 9mm 135 GR FlexLock 20 Rounds", "9mm", AmmoCategory.DEFENSE to 20),
            Triple("FEDERAL American Eagle .45 ACP 230 GR FMJ 50 Cartridges", ".45 ACP", AmmoCategory.PRACTICE to 50),
            Triple("WINCHESTER 5.56 NATO 55 GR M193 200 Rds Value Pack", "5.56 / .223", AmmoCategory.PRACTICE to 200),
            Triple("CCI Quiet-22 .22 LR 40 GR Subsonic 50 Cartridges", ".22 LR", AmmoCategory.SUBSONIC to 50),
            Triple("Federal Top Gun 12 Gauge #8 Shot 25 Shells", "12 ga", AmmoCategory.TARGET to 25),
            Triple("Winchester Super-X 12 Gauge 00 Buck 10 Shells", "12 ga", AmmoCategory.DEFENSE to 10)
        )
        for ((text, expectedCal, catAndQty) in cases) {
            val (expectedCat, expectedQty) = catAndQty
            val parsed = AmmoLabelParser.parse(text)
            assertEquals(1, parsed.size, "Expected 1 item for: $text")
            val item = parsed.first()
            assertEquals(expectedCal, item.caliber, "Caliber mismatch for: $text")
            assertEquals(expectedCat, item.category, "Category mismatch for: $text")
            assertEquals(expectedQty, item.totalRounds, "Round count mismatch for: $text")
        }
    }

    @Test
    fun parsesSanitizedAmmoHeroMixedOrderAndAllocatesTaxes() {
        val order = """
            Order 00000001
            Order summary
            -------------
            MaxxTech - 9mm Luger Ammunition 115 Grain Full Metal
            Jacket 1150 FPS × 1

            1000

            ${'$'}274.49

            Hornady Critical Duty +P FlexLock Duty Hornady FlexLock
            135 Grain 9mm Luger/Parabellum 1110 fps 000000000000 × 1

            50

            ${'$'}68.74

            Subtotal

            ${'$'}343.23

            Shipping

            ${'$'}0.00

            Taxes

            ${'$'}33.46

            Total

            ${'$'}376.69 USD

            Customer information
            Jane Doe
        """.trimIndent()

        val items = AmmoLabelParser.parse(order)
        assertEquals(2, items.size)

        val practice = items[0]
        assertEquals("9mm", practice.caliber)
        assertEquals(AmmoCategory.PRACTICE, practice.category)
        assertEquals(1000, practice.totalRounds)
        assertNotNull(practice.totalPaid)

        val defense = items[1]
        assertEquals("9mm", defense.caliber)
        assertEquals(AmmoCategory.DEFENSE, defense.category)
        assertEquals(50, defense.totalRounds)
        assertNotNull(defense.totalPaid)

        // Taxes allocated proportionally so combined total matches $376.69
        val sumLanded = practice.totalPaid + defense.totalPaid
        assertTrue(abs(sumLanded - 376.69) < 0.05, "Expected landed sum ~376.69, got $sumLanded")
    }

    @Test
    fun parsesSanitizedAmmoHeroCaseAndSkipsShippingInsurance() {
        val order = """
            Order summary
            -------------
            Shipping items
            ---------------
            Standard Shipping - Ground

            Fiocchi Pistol Shooting Dynamics 9mm Luger 124Gr FMJ
            Ammunition 1150 FPS × 1

            2000

            ${'$'}619.89

            Shipping not required items
            ----------------------------
            Shipping Insurance × 1

            1

            ${'$'}43.39

            Subtotal

            ${'$'}663.28

            Shipping

            ${'$'}0.00

            Taxes

            ${'$'}60.44

            Total

            ${'$'}723.72 USD
        """.trimIndent()

        val items = AmmoLabelParser.parse(order)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("9mm", item.caliber)
        assertEquals(AmmoCategory.PRACTICE, item.category)
        assertEquals(2000, item.totalRounds)
    }

    @Test
    fun parsesSanitizedAmmoHeroMultiplierAsSubsonic() {
        val order = """
            Order summary
            -------------
            Remington UMC Full Metal Jacket 147 Grain 9mm
            Luger/Parabellum 990 fps 000000000000 × 2

            1000

            ${'$'}521.98

            Subtotal

            ${'$'}521.98

            Shipping

            ${'$'}0.00

            Taxes

            ${'$'}50.89

            Total

            ${'$'}572.87 USD
        """.trimIndent()

        val items = AmmoLabelParser.parse(order)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("9mm", item.caliber)
        assertEquals(AmmoCategory.SUBSONIC, item.category)
        assertEquals(1000, item.roundsPerBox)
        assertEquals(2, item.boxCount)
        assertEquals(2000, item.totalRounds)
        assertNotNull(item.totalPaid)
        assertTrue(abs(item.totalPaid - 572.87) < 0.05)
    }

    @Test
    fun weightedAverageRestockAndLowStockAlertReset() {
        val initial = AmmoInventoryEngine.applyRestock(
            existing = null,
            caliber = "9mm",
            category = AmmoCategory.PRACTICE,
            qty = 200,
            totalPaid = 40.00, // $0.20/rd
            note = "Blazer 115gr",
            purchaseDate = "2026-12-01",
            purchaseId = "p1",
            nowIso = "2026-12-01T12:00:00Z",
            lowStockThresholdOverride = 300
        )
        assertEquals(200, initial.roundsRemaining)
        assertEquals(0.20, initial.weightedAvgCpr)
        assertTrue(initial.isLowStock)
        assertTrue(initial.shouldShowHomeAlert)

        val dismissed = initial.copy(dismissedLowStockAt = 200)
        assertFalse(dismissed.shouldShowHomeAlert)

        // Restocking above threshold clears dismissal & computes weighted avg
        val restocked = AmmoInventoryEngine.applyRestock(
            existing = dismissed,
            caliber = "9mm",
            category = AmmoCategory.PRACTICE,
            qty = 200,
            totalPaid = 60.00, // $0.30/rd -> combined avg $0.25/rd
            note = "Fiocchi 124gr",
            purchaseDate = "2026-12-02",
            purchaseId = "p2",
            nowIso = "2026-12-02T12:00:00Z"
        )
        assertEquals(400, restocked.roundsRemaining)
        assertEquals(0.25, restocked.weightedAvgCpr)
        assertFalse(restocked.isLowStock)
        assertEquals(null, restocked.dismissedLowStockAt)
        assertEquals(2, restocked.purchases.size)
    }

    @Test
    fun sessionBucketDeltasRestoreOnEditAndDelete() {
        val bucketId = AmmoInventoryEngine.bucketId("9mm", AmmoCategory.PRACTICE)
        val s1 = Session(
            id = "s1",
            sessionDate = "2026-12-01",
            firearmEntries = listOf(
                FirearmEntry(firearmId = "g1", roundsFired = 150, ammoBucketId = bucketId, ammoDeductedRounds = 150)
            )
        )
        assertEquals(mapOf(bucketId to -150), AmmoInventoryEngine.calculateSessionBucketDeltas(null, s1))

        val s1Edited = s1.copy(
            firearmEntries = listOf(
                FirearmEntry(firearmId = "g1", roundsFired = 200, ammoBucketId = bucketId, ammoDeductedRounds = 200)
            )
        )
        assertEquals(mapOf(bucketId to -50), AmmoInventoryEngine.calculateSessionBucketDeltas(s1, s1Edited))
        assertEquals(mapOf(bucketId to 200), AmmoInventoryEngine.calculateSessionBucketDeltas(s1Edited, null))
    }

    @Test
    fun parsesOcrReceiptQuirksSameLineAndAsciiMultiplier() {
        val ocrReceipt = """
            Order summary
            MaxxTech 9mm Luger 115 GR FMJ x 2 1000 ${'$'} 274.49
            Hornady Critical Duty 9mm 135gr FlexLock 50 ${'$'} 68.74
            Shipping Insurance x1 ${'$'} 19.99
            Subtotal ${'$'} 363.22
            Taxes ${'$'} 33.46
            Total ${'$'} 396.68
        """.trimIndent()
        val items = AmmoLabelParser.parse(ocrReceipt)
        assertEquals(2, items.size)
        assertEquals("9mm", items[0].caliber)
        assertEquals(AmmoCategory.PRACTICE, items[0].category)
        assertEquals(2000, items[0].totalRounds)
        assertEquals("9mm", items[1].caliber)
        assertEquals(AmmoCategory.DEFENSE, items[1].category)
        assertEquals(50, items[1].totalRounds)
    }

    @Test
    fun parsesShopifyMobileScreenshotRowOrderedAndColumnOrdered() {
        // 1. Row-reconstructed output (Android ML Kit & iOS Apple Vision with boundingBox row sorting)
        val rowOrdered = """
            Delivered Nov 30
            Leave review with shop
            MaxxTech - 9mm Luger Ammunition  ${'$'}274.49
            Tech  115 Grain Full Metal Jacket 1150 FPS
            50  1000
            Hornady Critical Duty +P FlexLock Duty  ${'$'}68.74
            Hornady FlexLock 135 Grain 9mm
            Luger/Parabellum 1110 fps
            000000000000
            50
            Subtotal · 2 items  ${'$'}343.23
            Shipping  Free
            Taxes  ${'$'}33.46
            Total  USD ${'$'}376.69
            Contact
            example@example.com
        """.trimIndent()
        val rowItems = AmmoLabelParser.parse(rowOrdered)
        assertEquals(2, rowItems.size, "Expected both ammo items from row-ordered Shopify screenshot")
        assertEquals("9mm", rowItems[0].caliber)
        assertEquals(AmmoCategory.PRACTICE, rowItems[0].category)
        assertEquals(1000, rowItems[0].totalRounds)
        assertEquals("9mm", rowItems[1].caliber)
        assertEquals(AmmoCategory.DEFENSE, rowItems[1].category)
        assertEquals(50, rowItems[1].totalRounds)
        assertNotNull(rowItems[0].totalPaid)
        assertNotNull(rowItems[1].totalPaid)
        assertTrue(abs(rowItems[0].totalPaid!! + rowItems[1].totalPaid!! - 376.69) < 0.05)

        // 2. Column-separated fallback (all descriptions first, all prices at bottom)
        val colOrdered = """
            Delivered Nov 30
            Leave review with shop
            MaxxTech - 9mm Luger Ammunition
            115 Grain Full Metal Jacket 1150 FPS
            1000
            Hornady Critical Duty +P FlexLock Duty
            Hornady FlexLock 135 Grain 9mm
            Luger/Parabellum 1110 fps
            000000000000
            50
            Subtotal · 2 items
            Shipping
            Taxes
            Total
            ${'$'}274.49
            ${'$'}68.74
            ${'$'}343.23
            Free
            ${'$'}33.46
            USD ${'$'}376.69
        """.trimIndent()
        val colItems = AmmoLabelParser.parse(colOrdered)
        assertEquals(2, colItems.size, "Expected both ammo items from column-separated OCR fallback")
        assertEquals(1000, colItems[0].totalRounds)
        assertEquals(AmmoCategory.PRACTICE, colItems[0].category)
        assertEquals(50, colItems[1].totalRounds)
        assertEquals(AmmoCategory.DEFENSE, colItems[1].category)
        assertNotNull(colItems[0].totalPaid)
        assertNotNull(colItems[1].totalPaid)

        // 3. Thumbnail badge "1" right above first price line (exact real-device Pixel ML Kit output
        //    that caused Note="1" and $274.49 + $33.46 = $307.95 in v2.12.58!)
        val badgePrefixed = """
            Delivered Nov 30
            Leave review with shop
            1
            MaxxTech - 9mm Luger Ammunition  ${'$'}274.49
            50
            115 Grain Full Metal Jacket 1150 FPS
            1000
            1
            Hornady Critical Duty +P FlexLock Duty  ${'$'}68.74
            Hornady FlexLock 135 Grain 9mm
            Luger/Parabellum 1110 fps
            000000000000
            50
            Subtotal · 2 items  ${'$'}343.23
            Shipping  Free
            Taxes  ${'$'}33.46
            Total  USD ${'$'}376.69
        """.trimIndent()
        val badgeItems = AmmoLabelParser.parse(badgePrefixed)
        assertEquals(2, badgeItems.size, "Expected both ammo items even with thumbnail '1' badges")
        assertEquals(1000, badgeItems[0].totalRounds)
        assertEquals(AmmoCategory.PRACTICE, badgeItems[0].category)
        assertTrue(badgeItems[0].note.orEmpty().contains("MaxxTech"), "Note must not be thumbnail badge '1'")
        assertEquals(50, badgeItems[1].totalRounds)
        assertEquals(AmmoCategory.DEFENSE, badgeItems[1].category)
        assertTrue(badgeItems[1].note.orEmpty().contains("Hornady"))
        assertTrue(abs(badgeItems[0].totalPaid!! + badgeItems[1].totalPaid!! - 376.69) < 0.05)
    }

    @Test
    fun parseWithSourceSeparatesReceiptsFromBoxLabels() {
        // 1. Single-item receipt with totals must be classified as RECEIPT
        val singleReceipt = """
            Order summary
            Remington UMC Full Metal Jacket 147 Grain 9mm Luger 990 fps × 2
            1000
            ${'$'}524.98
            Subtotal  ${'$'}524.98
            Shipping  Free
            Taxes  ${'$'}47.89
            Total  ${'$'}572.87
        """.trimIndent()
        val singleReceiptRes = AmmoLabelParser.parseWithSource(singleReceipt)
        assertEquals(AmmoScanSource.RECEIPT, singleReceiptRes.source)
        assertEquals(1, singleReceiptRes.items.size)
        assertEquals(2000, singleReceiptRes.items.first().totalRounds)

        // 2. Multi-item receipt must be classified as RECEIPT
        val twoItemReceipt = """
            MaxxTech - 9mm Luger Ammunition  ${'$'}274.49
            115 Grain Full Metal Jacket 1150 FPS
            1000
            Hornady Critical Duty +P FlexLock Duty  ${'$'}68.74
            135 Grain 9mm Luger
            50
            Subtotal  ${'$'}343.23
            Taxes  ${'$'}33.46
            Total  USD ${'$'}376.69
        """.trimIndent()
        val twoItemRes = AmmoLabelParser.parseWithSource(twoItemReceipt)
        assertEquals(AmmoScanSource.RECEIPT, twoItemRes.source)
        assertEquals(2, twoItemRes.items.size)

        // 3. Plain box flap must be classified as BOX_LABEL
        val boxFlap = """
            Blazer Brass
            9mm Luger
            115 Grain FMJ
            50
        """.trimIndent()
        val boxRes = AmmoLabelParser.parseWithSource(boxFlap)
        assertEquals(AmmoScanSource.BOX_LABEL, boxRes.source)
        assertEquals(1, boxRes.items.size)

        // 4. Box flap with a single price sticker (no receipt totals/order markers) stays BOX_LABEL
        val boxWithSticker = """
            Federal American Eagle
            9mm Luger 115 Grain FMJ
            50
            ${'$'}14.99
        """.trimIndent()
        val stickerRes = AmmoLabelParser.parseWithSource(boxWithSticker)
        assertEquals(AmmoScanSource.BOX_LABEL, stickerRes.source)
        assertEquals(1, stickerRes.items.size)
        assertEquals(50, stickerRes.items.first().roundsPerBox)

        // 5. Explicit button entrypoints never guess
        val explicitReceipt = AmmoLabelParser.parseReceipt(boxWithSticker)
        assertEquals(AmmoScanSource.RECEIPT, explicitReceipt.source)
        assertEquals(1, explicitReceipt.items.size)
        val explicitBox = AmmoLabelParser.parseBoxLabel(singleReceipt)
        assertEquals(AmmoScanSource.BOX_LABEL, explicitBox.source)
        assertEquals(1, explicitBox.items.size)
    }

    @Test
    fun parsesGmailVerticallyCenteredPriceWithoutSplittingItem() {
        // Real Gmail mobile email layout where `$521.98` is vertically centered next to
        // "Luger/Parabellum" instead of the first or last line of the item block.
        val gmailSingle = """
            Order summary
            Remington UMC
            Full Metal Jacket
            147 Grain 9mm
            Luger/Parabellum  ${'$'}521.98
            990 fps
            000000000000 × 2
            1000
            Subtotal  ${'$'}521.98
            Shipping  ${'$'}0.00
            Taxes  ${'$'}50.89
            Total  ${'$'}572.87 USD
        """.trimIndent()
        val singleRes = AmmoLabelParser.parseReceipt(gmailSingle)
        assertEquals(AmmoScanSource.RECEIPT, singleRes.source)
        assertEquals(1, singleRes.items.size, "Must NOT split a single wrapped Gmail item at its centered price")
        val item = singleRes.items.first()
        assertEquals("9mm", item.caliber)
        assertEquals(AmmoCategory.SUBSONIC, item.category)
        assertEquals(1000, item.roundsPerBox)
        assertEquals(2, item.boxCount)
        assertEquals(2000, item.totalRounds)
        assertTrue(abs(item.totalPaid!! - 572.87) < 0.02, "Expected landed total 572.87, got ${item.totalPaid}")
        assertTrue(item.note.orEmpty().contains("Remington UMC"))

        // Multi-item vertically centered email layout: each item keeps lines above AND below its price.
        val gmailTwo = """
            Order summary
            Remington UMC
            Full Metal Jacket
            147 Grain 9mm
            Luger/Parabellum  ${'$'}260.99
            990 fps
            1000
            Hornady Critical Duty
            FlexLock 135 Grain 9mm
            Luger/Parabellum  ${'$'}68.74
            1110 fps
            50
            Subtotal  ${'$'}329.73
            Shipping  ${'$'}0.00
            Taxes  ${'$'}32.15
            Total  ${'$'}361.88 USD
        """.trimIndent()
        val twoRes = AmmoLabelParser.parseReceipt(gmailTwo)
        assertEquals(2, twoRes.items.size, "Expected 2 items in vertically centered multi-item Gmail layout")
        assertEquals(AmmoCategory.SUBSONIC, twoRes.items[0].category)
        assertEquals(1000, twoRes.items[0].totalRounds)
        assertEquals(AmmoCategory.DEFENSE, twoRes.items[1].category)
        assertEquals(50, twoRes.items[1].totalRounds)
        assertTrue(abs(twoRes.items[0].totalPaid!! + twoRes.items[1].totalPaid!! - 361.88) < 0.05)
    }

    @Test
    fun boxLabelNormalizesSplitGrainDigitsStripsBoilerplateAndDetectsHyphenatedHollowPoint() {
        val blazerOcr = """
            CCi Powered by USA MADE IN
            BLaZeA 9MM BLAZPR
            1 15 Grain Jacketed Hollow-Point
            20
            BRASS CASE CENTERFIRE CARTRIDGES/CARTOUCHES
            WARNING: See all warnings on back panel
        """.trimIndent()
        val res = AmmoLabelParser.parseBoxLabel(blazerOcr)
        assertEquals(AmmoScanSource.BOX_LABEL, res.source)
        val item = res.items.single()
        assertEquals("9mm", item.caliber)
        assertEquals(AmmoCategory.DEFENSE, item.category)
        assertEquals(20, item.roundsPerBox)
        val note = item.note.orEmpty()
        assertTrue(note.contains("115gr"), "Expected normalized '115gr' in note, got: $note")
        assertFalse(note.contains("Powered by", ignoreCase = true), "Expected boilerplate stripped, got: $note")
        assertFalse(note.contains("MADE IN", ignoreCase = true), "Expected boilerplate stripped, got: $note")
        assertFalse(note.contains("WARNING", ignoreCase = true), "Expected warning stripped, got: $note")

        // Split digits on 147gr must still detect Subsonic correctly
        val subsonicSplit = AmmoLabelParser.parseBoxLabel("9mm Luger\n1 47 Grain FMJ\n50").items.single()
        assertEquals(AmmoCategory.SUBSONIC, subsonicSplit.category)
        assertTrue(subsonicSplit.note.orEmpty().contains("147gr"))
    }

    @Test
    fun detectsPurchaseDatesAndFindsUnlinkedPastSessionsOnly() {
        // ISO, US slash, and month-name without year (rolls back a year when after todayIso)
        assertEquals("2026-11-30", AmmoLabelParser.detectPurchaseDate("Order date: 2026-11-30", "2026-12-31"))
        assertEquals("2026-11-30", AmmoLabelParser.detectPurchaseDate("Purchased 11/30/2026", "2026-12-31"))
        assertEquals("2026-11-30", AmmoLabelParser.detectPurchaseDate("Delivered Nov 30", "2026-12-31"))
        assertEquals("2026-11-30", AmmoLabelParser.detectPurchaseDate("Delivered Nov 30", "2027-01-10"))
        assertEquals(null, AmmoLabelParser.detectPurchaseDate("2027-05-01", "2026-12-31"))

        val f9 = com.rangevault.model.Firearm(id = "f1", name = "HK VP9", caliber = "9mm Luger")
        val f45 = com.rangevault.model.Firearm(id = "f2", name = "1911", caliber = ".45 ACP")
        val before = Session(
            id = "s0",
            sessionDate = "2026-11-29",
            sessionType = com.rangevault.model.SessionType.LIVE_FIRE,
            firearmEntries = listOf(FirearmEntry(firearmId = "f1", firearmNameSnapshot = "HK VP9", roundsFired = 100))
        )
        val afterMatch = Session(
            id = "s1",
            sessionDate = "2026-12-05",
            sessionType = com.rangevault.model.SessionType.LIVE_FIRE,
            firearmEntries = listOf(
                FirearmEntry(firearmId = "f1", firearmNameSnapshot = "HK VP9", roundsFired = 150),
                FirearmEntry(firearmId = "f2", firearmNameSnapshot = "1911", roundsFired = 50)
            )
        )
        val alreadyLinked = Session(
            id = "s2",
            sessionDate = "2026-12-10",
            sessionType = com.rangevault.model.SessionType.LIVE_FIRE,
            firearmEntries = listOf(
                FirearmEntry(
                    firearmId = "f1",
                    firearmNameSnapshot = "HK VP9",
                    roundsFired = 100,
                    ammoBucketId = "9mm__practice",
                    ammoDeductedRounds = 100
                )
            )
        )
        val dryFire = Session(
            id = "s3",
            sessionDate = "2026-12-12",
            sessionType = com.rangevault.model.SessionType.DRY_FIRE,
            firearmEntries = listOf(FirearmEntry(firearmId = "f1", firearmNameSnapshot = "HK VP9", roundsFired = 50))
        )
        val matchSession = Session(
            id = "s_match",
            sessionDate = "2026-12-14",
            sessionType = com.rangevault.model.SessionType.MATCH,
            firearmEntries = listOf(FirearmEntry(firearmId = "f1", firearmNameSnapshot = "HK VP9", roundsFired = 180))
        )
        val classSession = Session(
            id = "s_class",
            sessionDate = "2026-12-16",
            sessionType = com.rangevault.model.SessionType.CLASS,
            firearmEntries = listOf(FirearmEntry(firearmId = "f1", firearmNameSnapshot = "HK VP9", roundsFired = 250))
        )

        val matches = AmmoInventoryEngine.findUnlinkedSessionsForBuckets(
            sessions = listOf(before, afterMatch, alreadyLinked, dryFire, matchSession, classSession),
            firearms = listOf(f9, f45),
            purchaseDate = "2026-11-30",
            savedBuckets = listOf("9mm" to AmmoCategory.DEFENSE, "9mm" to AmmoCategory.PRACTICE)
        )
        assertEquals(
            listOf("s_class", "s_match", "s1"),
            matches.map { it.session.id },
            "All unlinked non-DRY_FIRE (LIVE_FIRE, MATCH, CLASS) 9mm entries on/after purchaseDate should match"
        )
        assertEquals(250, matches.first().roundsFired)
        assertEquals("9mm__practice", matches.first().defaultBucketId, "Should default to Practice when both Practice & Defense saved")
        assertEquals(2, matches.first().candidateBuckets.size)

        // Session pointing to a deleted bucket must be treated as unlinked when existingBucketIds is provided
        val orphanedSession = Session(
            id = "s4",
            sessionDate = "2026-12-15",
            sessionType = com.rangevault.model.SessionType.LIVE_FIRE,
            firearmEntries = listOf(
                FirearmEntry(
                    firearmId = "f1",
                    firearmNameSnapshot = "HK VP9",
                    roundsFired = 75,
                    ammoBucketId = "9mm__defense",
                    ammoDeductedRounds = 75
                )
            )
        )
        val orphanMatches = AmmoInventoryEngine.findUnlinkedSessionsForBuckets(
            sessions = listOf(alreadyLinked, orphanedSession),
            firearms = listOf(f9),
            purchaseDate = "2026-11-30",
            savedBuckets = listOf("9mm" to AmmoCategory.PRACTICE),
            existingBucketIds = setOf("9mm__practice")
        )
        assertEquals(listOf("s4"), orphanMatches.map { it.session.id }, "Orphaned session pointing to deleted bucket must reappear")
    }

    @Test
    fun parsesAmmoHeroPdfWhereVariantCountSitsBelowPriceLine() {
        // Mirrors real 2-page print-to-PDF layout where "$619.89" aligns with the middle
        // description line ("124Gr FMJ ... × 1") and "2000" sits on the line right below it.
        val pdfText = """
            Order confirmed
            Tue, Nov 17, 2026 at 3:09 PM
            Order summary
            Shipping items
            Standard Shipping - Ground
            Fiocchi Pistol Shooting Dynamics 9mm Luger
            124Gr FMJ Ammunition 1150 FPS × 1  ${'$'}619.89
            2000
            Shipping not required items
            Shipping Insurance × 1  ${'$'}43.39
            1
            Subtotal  ${'$'}663.28
            Shipping  ${'$'}0.00
            Taxes  ${'$'}60.44
            Total  ${'$'}723.72 USD
            Customer information
        """.trimIndent()
        val res = AmmoLabelParser.parseReceipt(pdfText, todayIso = "2026-12-31")
        assertEquals(AmmoScanSource.RECEIPT, res.source)
        assertEquals("2026-11-17", res.detectedDate)
        assertEquals(1, res.items.size, "Shipping Insurance must be skipped, leaving 1 ammo item")
        val item = res.items.single()
        assertEquals("9mm", item.caliber)
        assertEquals(AmmoCategory.PRACTICE, item.category)
        assertEquals(2000, item.roundsPerBox)
        assertEquals(1, item.boxCount)
        assertEquals(2000, item.totalRounds)
        assertTrue(abs(item.totalPaid!! - 680.33) < 0.02, "Expected ammo+tax 680.33, got ${item.totalPaid}")
        assertTrue(item.note.orEmpty().contains("Fiocchi"))
    }

    @Test
    fun parsesShipStationShipmentTableWithoutMisreadingQtyAsTwoRounds() {
        // Shape A: OCR places Qty column "2" on the end of line 1 right after "1000"
        val shapeA = """
            Your order has been delivered!
            Tue, Dec 1, 2026 at 2:07 AM
            This shipment included the following items:
            Item #  Description  Qty
            MAG-9B-1000  Magtech Ammo 9mm 124gr FMJ 1109 FPS 50/Box [20 Boxes] 1000  2
            Rounds Free Shipping
            Thank you for your business.
        """.trimIndent()
        val resA = AmmoLabelParser.parseReceipt(shapeA, todayIso = "2026-12-31")
        assertEquals("2026-12-01", resA.detectedDate)
        val itemA = resA.items.single()
        assertEquals("9mm", itemA.caliber)
        assertEquals(AmmoCategory.PRACTICE, itemA.category)
        assertEquals(1000, itemA.roundsPerBox)
        assertEquals(2, itemA.boxCount)
        assertEquals(2000, itemA.totalRounds)
        assertTrue(itemA.note.orEmpty().contains("Magtech"), "Expected brand in note, got: ${itemA.note}")

        // Shape B: Qty column "2" sits standalone below the wrapped description
        val shapeB = """
            Your order has been delivered!
            Tue, Dec 1, 2026 at 2:07 AM
            This shipment included the following items:
            Item #  Description  Qty
            MAG-9B-1000
            Magtech Ammo 9mm 124gr FMJ 1109 FPS 50/Box [20 Boxes] 1000
            Rounds Free Shipping
            2
            Thank you for your business.
        """.trimIndent()
        val resB = AmmoLabelParser.parseReceipt(shapeB, todayIso = "2026-12-31")
        assertEquals(2000, resB.items.single().totalRounds)
        assertEquals(1000, resB.items.single().roundsPerBox)
        assertEquals(2, resB.items.single().boxCount)
    }

    @Test
    fun removePurchaseSubtractsRoundsAndRecalculatesAvgCpr() {
        val b1 = AmmoInventoryEngine.applyRestock(
            existing = null,
            caliber = "9mm",
            category = AmmoCategory.PRACTICE,
            qty = 1000,
            totalPaid = 250.0,
            note = "First",
            purchaseDate = "2026-11-01",
            purchaseId = "p1",
            nowIso = "2026-11-01T12:00:00Z"
        )
        val b2 = AmmoInventoryEngine.applyRestock(
            existing = b1,
            caliber = "9mm",
            category = AmmoCategory.PRACTICE,
            qty = 2000,
            totalPaid = 680.0,
            note = "Bad import",
            purchaseDate = "2026-12-01",
            purchaseId = "p2",
            nowIso = "2026-12-01T12:00:00Z"
        )
        assertEquals(3000, b2.roundsRemaining)

        // Removing the bad second purchase leaves the first intact with exact $/rd = $0.25
        val reverted = AmmoInventoryEngine.removePurchase(b2, "p2", "2026-12-02T12:00:00Z")
        assertEquals(1000, reverted.roundsRemaining)
        assertEquals(1, reverted.purchases.size)
        assertEquals("p1", reverted.purchases.single().id)
        assertTrue(abs(reverted.weightedAvgCpr!! - 0.25) < 0.001)

        // Removing the last purchase drops rounds to 0 and clears weightedAvgCpr to null
        val empty = AmmoInventoryEngine.removePurchase(reverted, "p1", "2026-12-03T12:00:00Z")
        assertEquals(0, empty.roundsRemaining)
        assertTrue(empty.purchases.isEmpty())
        assertEquals(null, empty.weightedAvgCpr)
    }

    @Test
    fun caliberMatchingNormalizesRifleAndPistolAliases() {
        assertTrue(AmmoInventoryEngine.caliberMatches("5.56 / .223", "5.56"))
        assertTrue(AmmoInventoryEngine.caliberMatches("9mm Luger", "9mm"))
        assertTrue(AmmoInventoryEngine.caliberMatches("12 ga", "12 Gauge"))
        assertFalse(AmmoInventoryEngine.caliberMatches("9mm", ".45 ACP"))
    }

    @Test
    fun categoryDefaultThresholdsAndLegacyMigration() {
        assertEquals(500, AmmoInventoryEngine.defaultLowThreshold("9mm", AmmoCategory.PRACTICE))
        assertEquals(1000, AmmoInventoryEngine.defaultLowThreshold(".22 LR", AmmoCategory.PRACTICE))
        assertEquals(150, AmmoInventoryEngine.defaultLowThreshold("12 ga", AmmoCategory.PRACTICE))
        assertEquals(0, AmmoInventoryEngine.defaultLowThreshold("9mm", AmmoCategory.DEFENSE))
        assertEquals(0, AmmoInventoryEngine.defaultLowThreshold("12 ga", AmmoCategory.DEFENSE))
        assertEquals(200, AmmoInventoryEngine.defaultLowThreshold("9mm", AmmoCategory.SUBSONIC))
        assertEquals(50, AmmoInventoryEngine.defaultLowThreshold("9mm", AmmoCategory.MATCH))
        assertEquals(50, AmmoInventoryEngine.defaultLowThreshold("12 ga", AmmoCategory.TARGET))
        assertEquals(20, AmmoInventoryEngine.defaultLowThreshold(".308", AmmoCategory.HUNTING))

        // Legacy un-customized Defense bucket (100) migrates to 0 (no alert)
        val oldDefense = AmmoBucket(
            id = "9mm__defense",
            caliber = "9mm",
            category = AmmoCategory.DEFENSE,
            roundsRemaining = 50,
            lowStockThreshold = 100,
            dismissedLowStockAt = 50
        )
        val migratedDefense = AmmoInventoryEngine.migrateLegacyThreshold(oldDefense)
        assertEquals(0, migratedDefense.lowStockThreshold)
        assertEquals(null, migratedDefense.dismissedLowStockAt)
        assertFalse(migratedDefense.isLowStock)

        // Legacy shotgun Defense (25) migrates to 0
        val oldShotgunDef = AmmoBucket(
            id = "12_ga__defense",
            caliber = "12 ga",
            category = AmmoCategory.DEFENSE,
            roundsRemaining = 10,
            lowStockThreshold = 25
        )
        assertEquals(0, AmmoInventoryEngine.migrateLegacyThreshold(oldShotgunDef).lowStockThreshold)

        // Legacy Match (100 -> 50) & Hunting (60 -> 20)
        val oldMatch = AmmoBucket(id = "9mm__match", caliber = "9mm", category = AmmoCategory.MATCH, roundsRemaining = 60, lowStockThreshold = 100)
        assertEquals(50, AmmoInventoryEngine.migrateLegacyThreshold(oldMatch).lowStockThreshold)
        val oldHunting = AmmoBucket(id = "308__hunting", caliber = ".308", category = AmmoCategory.HUNTING, roundsRemaining = 20, lowStockThreshold = 60)
        assertEquals(20, AmmoInventoryEngine.migrateLegacyThreshold(oldHunting).lowStockThreshold)

        // User-customized Defense bucket (100 with customLowStockThreshold = true) is preserved
        val customDefense = oldDefense.copy(customLowStockThreshold = true)
        assertEquals(100, AmmoInventoryEngine.migrateLegacyThreshold(customDefense).lowStockThreshold)
    }

    @Test
    fun defenseRotationUsesFifoRemainingBatchesAndDismissal() {
        val oldBatch = AmmoPurchase(id = "p-old", date = "2025-10-01", qty = 50, totalPaid = 45.0, note = "HST 147gr")
        val freshBatch = AmmoPurchase(id = "p-new", date = "2026-11-15", qty = 50, totalPaid = 48.0, note = "Critical Duty")

        // 80 rds left spans into the 14-month-old batch -> rotation due
        val agingBucket = AmmoBucket(
            id = "9mm__defense",
            caliber = "9mm",
            category = AmmoCategory.DEFENSE,
            roundsRemaining = 80,
            lowStockThreshold = 0,
            purchases = listOf(freshBatch, oldBatch)
        )
        assertEquals(12, agingBucket.effectiveRotationMonths)
        val due = AmmoInventoryEngine.rotationDue(agingBucket, todayIso = "2026-12-31")
        assertNotNull(due)
        assertEquals("p-old", due.purchase.id)
        assertEquals(14, due.ageMonths)
        assertNotNull(AmmoInventoryEngine.shouldShowRotationHomeAlert(agingBucket, todayIso = "2026-12-31"))

        // Dismissing suppresses home alert for that batch
        val dismissed = agingBucket.copy(dismissedRotationPurchaseId = "p-old")
        assertEquals(null, AmmoInventoryEngine.shouldShowRotationHomeAlert(dismissed, todayIso = "2026-12-31"))

        // Once shot down to 50 rds, only the fresh Nov 2026 batch remains (FIFO) -> no rotation due
        val rotatedBucket = agingBucket.copy(roundsRemaining = 50)
        assertEquals(null, AmmoInventoryEngine.rotationDue(rotatedBucket, todayIso = "2026-12-31"))

        // Explicit rotationMonths = 0 turns rotation off even for Defense
        val disabled = agingBucket.copy(rotationMonths = 0)
        assertEquals(null, AmmoInventoryEngine.rotationDue(disabled, todayIso = "2026-12-31"))
    }

    @Test
    fun parsesTwoPageShopPdfWithWrappedFpsAndMaxxTech1000() {
        val page1 = """
            Orders
            Profile
            Confirmed Nov 23, 2026
            Order 00000000
            1
            Delivered Dec 7, 2026
            Dec 7, 2026 at 10:45 AM
            FedEx
            000000000000
            Leave review with
            1
            Delivered Nov 30, 2026
            Nov 30, 2026 at 4:47 PM
            FedEx
            000000000001
            Leave review with
            Buy again
        """.trimIndent()

        // Layout A: `$price` on first line, wrapped "FPS", standalone "1000"
        val layoutA = """
            $page1
            MaxxTech - 9mm Luger Ammunition 115 Grain Full Metal Jacket 1150  ${'$'}274.49
            FPS
            1000
            Hornady Critical Duty +P FlexLock Duty Hornady FlexLock 135 Grain  ${'$'}68.74
            9mm Luger/Parabellum 1110 fps 000000000000
            50
            Subtotal · 2 items ${'$'}343.23
            Shipping Free
            Taxes ${'$'}33.46
            Total USD ${'$'}376.69
            Contact example@example.com
        """.trimIndent()

        // Layout B: `$price` on its own line between "1150" and wrapped "FPS" + "1000"
        val layoutB = """
            $page1
            MaxxTech - 9mm Luger Ammunition 115 Grain Full Metal Jacket 1150
            ${'$'}274.49
            FPS
            1000
            Hornady Critical Duty +P FlexLock Duty Hornady FlexLock 135 Grain
            9mm Luger/Parabellum 1110 fps 000000000000
            50
            ${'$'}68.74
            Subtotal · 2 items ${'$'}343.23
            Taxes ${'$'}33.46
            Total USD ${'$'}376.69
            Contact example@example.com
        """.trimIndent()

        // Layout C: "FPS  1000" merged onto one row + "1  1000" badge variant
        val layoutC = """
            $page1
            MaxxTech - 9mm Luger Ammunition 115 Grain Full Metal Jacket 1150  ${'$'}274.49
            FPS  1000
            Hornady Critical Duty +P FlexLock Duty Hornady FlexLock 135 Grain  ${'$'}68.74
            9mm Luger/Parabellum 1110 fps 000000000000
            1  50
            Subtotal · 2 items ${'$'}343.23
            Taxes ${'$'}33.46
            Total USD ${'$'}376.69
        """.trimIndent()

        // Layout D: separate lines as extracted from PDF OCR
        val layoutD = """
            $page1
            MaxxTech - 9mm Luger Ammunition 115 Grain Full Metal Jacket 1150
            FPS
            1
            1000
            ${'$'}274.49
            Hornady Critical Duty +P FlexLock Duty Hornady FlexLock 135 Grain
            9mm Luger/Parabellum 1110 fps 000000000000
            1
            50
            ${'$'}68.74
            Subtotal · 2 items ${'$'}343.23
            Shipping Free
            Taxes ${'$'}33.46
            Total USD ${'$'}376.69
            Contact example@example.com
        """.trimIndent()

        listOf(layoutA, layoutB, layoutC, layoutD).forEachIndexed { idx, sample ->
            val res = AmmoLabelParser.parseReceipt(sample, todayIso = "2027-01-01")
            assertEquals("2026-11-23", res.detectedDate, "Layout $idx date")
            assertEquals(2, res.items.size, "Layout $idx item count")
            val maxx = res.items[0]
            val horn = res.items[1]
            assertEquals("9mm", maxx.caliber, "Layout $idx maxx caliber")
            assertEquals(AmmoCategory.PRACTICE, maxx.category, "Layout $idx maxx category")
            assertEquals(1000, maxx.totalRounds, "Layout $idx maxx rounds")
            assertEquals("9mm", horn.caliber, "Layout $idx hornady caliber")
            assertEquals(AmmoCategory.DEFENSE, horn.category, "Layout $idx hornady category")
            assertEquals(50, horn.totalRounds, "Layout $idx hornady rounds")
            val combined = (maxx.totalPaid ?: 0.0) + (horn.totalPaid ?: 0.0)
            assertTrue(abs(combined - 376.69) < 0.05, "Layout $idx combined total=$combined")
        }
    }

    @Test
    fun parsesShopQuantity4000AndLargePackSizesAndFlagsUnknownRounds() {
        val pdfText = """
            Orders
            Profile
            Confirmed Feb 1, 2026
            Order 00000000
            Confirmed
            Feb 1, 2026 at 1:28 PM
            1
            Magtech 9mm Luger Zinc plated Steel Case 115 Grain Full Metal  ${'$'}784.08
            Jacket(FMJ)
            Quantity: 4000
            Subtotal ${'$'}784.08
            Shipping Free
            Taxes ${'$'}71.55
            Total USD ${'$'}855.63
            Contact example@example.com
            Ship to Sample Buyer
        """.trimIndent()

        val res = AmmoLabelParser.parseReceipt(pdfText, todayIso = "2027-01-01")
        assertEquals("2026-02-01", res.detectedDate)
        assertEquals(1, res.items.size)
        val item = res.items.single()
        assertEquals("9mm", item.caliber)
        assertEquals(AmmoCategory.PRACTICE, item.category)
        assertEquals(4000, item.totalRounds)
        assertTrue(item.detectedRounds)
        assertNotNull(item.totalPaid)
        assertTrue(abs(item.totalPaid - 855.63) < 0.05)

        // Comma-formatted Qty: 4,000 and large standalone 5000
        val commaText = "Blazer 9mm 115gr FMJ  ${'$'}800.00\nQty: 4,000\nTotal ${'$'}800.00"
        val commaRes = AmmoLabelParser.parseReceipt(commaText, todayIso = "2027-01-01")
        assertEquals(4000, commaRes.items.single().totalRounds)
        assertTrue(commaRes.items.single().detectedRounds)

        val bulk5000 = "Federal 9mm 115gr FMJ  ${'$'}999.00\n5000\nTotal ${'$'}999.00"
        val bulkRes = AmmoLabelParser.parseReceipt(bulk5000, todayIso = "2027-01-01")
        assertEquals(5000, bulkRes.items.single().totalRounds)
        assertTrue(bulkRes.items.single().detectedRounds)

        // When round count is genuinely absent, detectedRounds must be false so the UI flags it
        val missingCount = "Federal 9mm 115gr FMJ  ${'$'}24.99\nTotal ${'$'}24.99"
        val missingRes = AmmoLabelParser.parseReceipt(missingCount, todayIso = "2027-01-01")
        assertFalse(missingRes.items.single().detectedRounds)

        // OCR glyph junk like "{AIH}" above the product line must never become the brand/grain note
        val noisyGlyphText = "{AIH}\nMagtech 9mm Luger Zinc plated Steel Case 115 Grain FMJ  ${'$'}784.08\nQuantity: 4000\nTotal ${'$'}855.63"
        val noisyRes = AmmoLabelParser.parseReceipt(noisyGlyphText, todayIso = "2027-01-01")
        val noisyNote = noisyRes.items.single().note.orEmpty()
        assertFalse(noisyNote.contains("AIH"), "Unexpected OCR glyph in note: $noisyNote")
        assertTrue(noisyNote.contains("Magtech", ignoreCase = true), "Expected Magtech in note, got: $noisyNote")
    }

    @Test
    fun redactForAiParseStripsPiiAndPreservesOrderItemsAndDates() {
        val raw = """
            Order summary
            Confirmed Feb 1, 2026
            Magtech 9mm Luger 115 Grain FMJ ${'$'}784.08
            Quantity: 4000
            FedEx tracking 385416461846
            Subtotal ${'$'}784.08
            Taxes ${'$'}71.55
            Total USD ${'$'}855.63
            Contact
            sample.buyer@example.com
            555-123-4567
            Ship to
            Jane Doe
            123 Example Street, Anytown CA 94000
            Payment
            Visa ending in 4242 · Paid Jan 30, 2026
        """.trimIndent()

        val redacted = AmmoAiClient.redactForAiParse(raw)
        assertTrue(redacted.contains("Magtech 9mm Luger 115 Grain FMJ"))
        assertTrue(redacted.contains("Quantity: 4000"))
        assertTrue(redacted.contains("Total USD ${'$'}855.63"))
        assertTrue(redacted.contains("Confirmed Feb 1, 2026"))
        assertTrue(redacted.contains("Jan 30, 2026"))
        assertFalse(redacted.contains("sample.buyer@example.com"))
        assertFalse(redacted.contains("555-123-4567"))
        assertFalse(redacted.contains("123 Example Street"))
        assertFalse(redacted.contains("Jane Doe"))
        assertFalse(redacted.contains("4242"))
        assertFalse(redacted.contains("385416461846"))

        // Invoice layout with Bill To / Ship To above Order Items must strip buyer PII and keep Order Items
        val invoiceRaw = """
            Bill To
            John Sample
            100 Main St, Sampletown CA 94000
            Phone: 5550001111
            Email: john@example.com
            Ship To
            John Sample
            200 Warehouse Rd
            Order Date: Nov 18th 2026
            Order Items
            Qty Code/SKU Product Name Price Total
            2 MAG-9B-1000 Magtech Ammo 9mm 124gr FMJ 1000 Rounds ${'$'}304.99 ${'$'}609.98
            Grand total ${'$'}609.98
        """.trimIndent()
        val invoiceRedacted = AmmoAiClient.redactForAiParse(invoiceRaw)
        assertFalse(invoiceRedacted.contains("John Sample"))
        assertFalse(invoiceRedacted.contains("100 Main St"))
        assertFalse(invoiceRedacted.contains("200 Warehouse Rd"))
        assertFalse(invoiceRedacted.contains("john@example.com"))
        assertTrue(invoiceRedacted.contains("Order Date: Nov 18th 2026"))
        assertTrue(invoiceRedacted.contains("Order Items"))
        assertTrue(invoiceRedacted.contains("Magtech Ammo 9mm 124gr FMJ 1000 Rounds"))
    }

    @Test
    fun aiDecodeResponseParsesValidJsonAndHandlesErrors() {
        val validJson = """
            {
              "source": "RECEIPT",
              "purchaseDate": "2026-02-01",
              "items": [
                {
                  "caliber": "9mm Luger",
                  "category": "PRACTICE",
                  "roundsPerBox": 4000,
                  "boxCount": 1,
                  "totalPaid": 855.63,
                  "note": "Magtech 115gr FMJ"
                }
              ],
              "remainingFreeScans": 2,
              "freeLimit": 3,
              "aiScansUsed": 1,
              "isPro": false
            }
        """.trimIndent()

        val ok = AmmoAiClient.decodeResponse(validJson, AmmoScanSource.RECEIPT)
        assertTrue(ok is AmmoAiOutcome.Success)
        assertEquals("2026-02-01", ok.result.detectedDate)
        assertEquals(2, ok.remainingFreeScans)
        assertEquals(1, ok.aiScansUsed)
        assertFalse(ok.isPro)
        val item = ok.result.items.single()
        assertEquals("9mm", item.caliber)
        assertEquals(AmmoCategory.PRACTICE, item.category)
        assertEquals(4000, item.totalRounds)
        assertTrue(item.detectedRounds)

        val bad = AmmoAiClient.decodeResponse("not json", AmmoScanSource.RECEIPT)
        assertTrue(bad is AmmoAiOutcome.Error)
    }

    @Test
    fun proFeatureGateTracksFreeAiAmmoScans() {
        val freeFresh = ProEntitlementState(isBillingConfigured = true, aiAmmoScansUsed = 0)
        assertEquals(3, ProFeatureGate.remainingFreeAiAmmoScans(freeFresh))
        assertTrue(ProFeatureGate.canUseAiAmmoScan(freeFresh))

        val freeExhausted = freeFresh.copy(aiAmmoScansUsed = 3)
        assertEquals(0, ProFeatureGate.remainingFreeAiAmmoScans(freeExhausted))
        assertFalse(ProFeatureGate.canUseAiAmmoScan(freeExhausted))

        val proExhausted = freeExhausted.copy(hasActiveSubscription = true)
        assertTrue(ProFeatureGate.canUseAiAmmoScan(proExhausted))

        val simulatedFree = proExhausted.copy(simulateFreeTier = true)
        assertFalse(ProFeatureGate.canUseAiAmmoScan(simulatedFree))
    }

    @Test
    fun sessionCostSnapshotsAndRollupSpendIgnoreUnpricedHistory() {
        val priced = Session(
            id = "s-priced",
            sessionDate = "2027-01-01",
            sessionType = com.rangevault.model.SessionType.LIVE_FIRE,
            totalRounds = 150,
            rangeFeeSnapshot = 25.0,
            firearmEntries = listOf(
                FirearmEntry(firearmId = "g1", roundsFired = 100, ammoBucketId = "9mm__practice", ammoCprSnapshot = 0.30),
                FirearmEntry(firearmId = "g2", roundsFired = 50, ammoBucketId = "9mm__defense", ammoCprSnapshot = 1.20)
            )
        )
        val unpricedOld = Session(
            id = "s-old",
            sessionDate = "2027-01-01",
            sessionType = com.rangevault.model.SessionType.LIVE_FIRE,
            totalRounds = 100,
            firearmEntries = listOf(FirearmEntry(firearmId = "g1", roundsFired = 100))
        )
        val dryFire = Session(
            id = "s-dry",
            sessionDate = "2027-01-01",
            sessionType = com.rangevault.model.SessionType.DRY_FIRE,
            rangeFeeSnapshot = 25.0
        )

        assertTrue(abs(RoundCountCalculator.sessionAmmoCost(priced)!! - 90.0) < 0.001)
        assertEquals(25.0, RoundCountCalculator.sessionRangeCost(priced))
        assertTrue(abs(RoundCountCalculator.sessionTotalCost(priced)!! - 115.0) < 0.001)
        assertEquals(null, RoundCountCalculator.sessionTotalCost(unpricedOld))
        assertEquals(null, RoundCountCalculator.sessionTotalCost(dryFire))

        val rollup = RoundCountCalculator.calculateRollups(listOf(priced, unpricedOld, dryFire), todayIso = "2027-01-01")
        assertTrue(abs(rollup.rolling30Days.totalSpend - 115.0) < 0.001)
        assertTrue(abs(rollup.yearToDate.totalSpend - 115.0) < 0.001)
        assertEquals(250, rollup.rolling30Days.totalRounds)

        // Old linked session without frozen snapshots falls back to current bucket CPR + matching range visitFee
        val practiceBucket = AmmoBucket(id = "9mm__practice", caliber = "9mm", category = AmmoCategory.PRACTICE, weightedAvgCpr = 0.32)
        val paidRange = com.rangevault.model.RangeLocation(id = "reeds", name = "Reed's Indoor Range", visitFee = 25.0)
        val oldLinked = Session(
            id = "s-old-linked",
            sessionDate = "2027-01-01",
            sessionType = com.rangevault.model.SessionType.LIVE_FIRE,
            rangeId = "reeds",
            location = "Reed's Indoor Range",
            totalRounds = 100,
            firearmEntries = listOf(FirearmEntry(firearmId = "g1", roundsFired = 100, ammoBucketId = "9mm__practice"))
        )
        val fallbackRollup = RoundCountCalculator.calculateRollups(
            listOf(priced, oldLinked),
            todayIso = "2027-01-01",
            ammoBuckets = listOf(practiceBucket),
            ranges = listOf(paidRange)
        )
        // priced stays frozen at 115.0 even though practiceBucket CPR is now 0.32; oldLinked = 100*0.32 + 25 = 57.0
        assertTrue(abs(fallbackRollup.rolling30Days.totalSpend - 172.0) < 0.001)
    }
}
