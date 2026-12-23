package com.example.data.model

object PropertyCatalog {
    const val PROPERTY_PULOSARI = "pulosari"
    const val PROPERTY_STUDIO = "studio"
    const val PROPERTY_IJEN = "ijen"

    val branches: List<PropertyBranch> = listOf(
        PropertyBranch(
            id = PROPERTY_PULOSARI,
            name = "Pulosari Living",
            address = "Jl. Pulosari",
            type = PropertyType.PENGINAPAN,
            pb1Percent = 0.10,
            totalRooms = 16
        ),
        PropertyBranch(
            id = PROPERTY_STUDIO,
            name = "Studio Living",
            address = "Jl. Salatiga",
            type = PropertyType.PENGINAPAN,
            pb1Percent = 0.10,
            totalRooms = 13
        ),
        PropertyBranch(
            id = PROPERTY_IJEN,
            name = "Kos Ijen",
            address = "Jl. Simpang Ijen",
            type = PropertyType.KOS,
            pb1Percent = 0.0,
            totalRooms = 24
        )
    )

    fun branchById(propertyId: String): PropertyBranch =
        branches.firstOrNull { it.id == propertyId } ?: branches.first()

    data class RoomSeed(
        val id: String,
        val propertyId: String,
        val roomNumber: String,
        val roomType: String,
        val floorLabel: String,
        val nightlyOrMonthlyRate: Long,
        val transitOrWeeklyRate: Long,
        val initialStatus: RoomStatus
    )

    fun initial53Rooms(): List<RoomSeed> {
        val rooms = mutableListOf<RoomSeed>()

        // 1. Pulosari Living: 8 Kamar 101..108 (Lt.1 Standard), 8 Kamar 201..208 (Lt.2 Deluxe)
        for (i in 1..8) {
            val num = (100 + i).toString()
            rooms += RoomSeed(
                id = "${PROPERTY_PULOSARI}_$num",
                propertyId = PROPERTY_PULOSARI,
                roomNumber = num,
                roomType = "Lt.1 Standard",
                floorLabel = "Lantai 1",
                nightlyOrMonthlyRate = 250_000L,
                transitOrWeeklyRate = 100_000L,
                initialStatus = RoomStatus.SIAP_HUNI
            )
        }
        for (i in 1..8) {
            val num = (200 + i).toString()
            rooms += RoomSeed(
                id = "${PROPERTY_PULOSARI}_$num",
                propertyId = PROPERTY_PULOSARI,
                roomNumber = num,
                roomType = "Lt.2 Deluxe",
                floorLabel = "Lantai 2",
                nightlyOrMonthlyRate = 325_000L,
                transitOrWeeklyRate = 130_000L,
                initialStatus = RoomStatus.SIAP_HUNI
            )
        }

        // 2. Studio Living: 7 Kamar S-01..S-07 (Studio Compact), 6 Kamar S-08..S-13 (Studio Loft)
        for (i in 1..7) {
            val num = "S-%02d".format(i)
            rooms += RoomSeed(
                id = "${PROPERTY_STUDIO}_$num",
                propertyId = PROPERTY_STUDIO,
                roomNumber = num,
                roomType = "Studio Compact",
                floorLabel = "Studio Lower",
                nightlyOrMonthlyRate = 275_000L,
                transitOrWeeklyRate = 110_000L,
                initialStatus = RoomStatus.SIAP_HUNI
            )
        }
        for (i in 8..13) {
            val num = "S-%02d".format(i)
            rooms += RoomSeed(
                id = "${PROPERTY_STUDIO}_$num",
                propertyId = PROPERTY_STUDIO,
                roomNumber = num,
                roomType = "Studio Loft",
                floorLabel = "Studio Loft",
                nightlyOrMonthlyRate = 350_000L,
                transitOrWeeklyRate = 140_000L,
                initialStatus = RoomStatus.SIAP_HUNI
            )
        }

        // 3. Kos Ijen: 12 Kamar K-01..K-12 (Lt.1 Std AC), 12 Kamar K-13..K-24 (Lt.2 Deluxe Balkon)
        for (i in 1..12) {
            val num = "K-%02d".format(i)
            rooms += RoomSeed(
                id = "${PROPERTY_IJEN}_$num",
                propertyId = PROPERTY_IJEN,
                roomNumber = num,
                roomType = "Lt.1 Std AC",
                floorLabel = "Lantai 1",
                nightlyOrMonthlyRate = 1_350_000L,
                transitOrWeeklyRate = 450_000L,
                initialStatus = RoomStatus.KOSONG
            )
        }
        for (i in 13..24) {
            val num = "K-%02d".format(i)
            rooms += RoomSeed(
                id = "${PROPERTY_IJEN}_$num",
                propertyId = PROPERTY_IJEN,
                roomNumber = num,
                roomType = "Lt.2 Deluxe Balkon",
                floorLabel = "Lantai 2",
                nightlyOrMonthlyRate = 1_650_000L,
                transitOrWeeklyRate = 550_000L,
                initialStatus = RoomStatus.KOSONG
            )
        }

        return rooms
    }

    data class StaffSeed(
        val id: String,
        val name: String,
        val pinCode: String,
        val assignedPropertyId: String,
        val shiftName: String
    )

    fun initialBranchStaff(): List<StaffSeed> = listOf(
        StaffSeed(
            id = "staff_pulosari_1",
            name = "Rina Pulosari",
            pinCode = "1111",
            assignedPropertyId = PROPERTY_PULOSARI,
            shiftName = "Shift Pagi (07:00-15:00)"
        ),
        StaffSeed(
            id = "staff_studio_1",
            name = "Dimas Studio",
            pinCode = "2222",
            assignedPropertyId = PROPERTY_STUDIO,
            shiftName = "Shift Siang (14:00-22:00)"
        ),
        StaffSeed(
            id = "staff_ijen_1",
            name = "Sari Kos Ijen",
            pinCode = "3333",
            assignedPropertyId = PROPERTY_IJEN,
            shiftName = "Penjaga Kos (08:00-17:00)"
        )
    )
}
