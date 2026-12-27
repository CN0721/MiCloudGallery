package com.micloud.gallery.data

object DemoData {
    fun albums(): List<Album> {
        val now = System.currentTimeMillis()
        return listOf(
            Album(id = "demo_album_1", name = "旅行随拍", mediaCount = 8, thumbnail = "demo://scene/1", updatedAt = now - 1_000L),
            Album(id = "demo_album_2", name = "城市夜色", mediaCount = 6, thumbnail = "demo://scene/4", updatedAt = now - 2_000L),
            Album(id = "demo_album_3", name = "自然风光", mediaCount = 4, thumbnail = "demo://scene/5", updatedAt = now - 3_000L),
        )
    }

    fun photos(): List<Photo> {
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        val scenes = listOf(
            "旅行随拍" to 1, "旅行随拍" to 2, "城市夜色" to 4, "自然风光" to 5,
            "旅行随拍" to 6, "自然风光" to 7, "城市夜色" to 8, "旅行随拍" to 9,
            "自然风光" to 10, "旅行随拍" to 11, "城市夜色" to 12, "旅行随拍" to 3,
            "自然风光" to 5, "城市夜色" to 4, "旅行随拍" to 1, "旅行随拍" to 2,
            "城市夜色" to 8, "自然风光" to 10,
        )
        return scenes.mapIndexed { i, (albumName, scene) ->
            val albumId = when (albumName) {
                "旅行随拍" -> "demo_album_1"
                "城市夜色" -> "demo_album_2"
                else -> "demo_album_3"
            }
            val isVideo = i in setOf(2, 7, 12, 16)
            val taken = now - i * 7L * 3600 * 1000 - 10L * 60 * 1000
            val url = "demo://scene/$scene"
            Photo(
                id = "demo_${if (isVideo) "video" else "photo"}_${i + 1}",
                albumId = albumId,
                fileName = if (isVideo) "示例视频${i + 1}.mp4" else "示例照片${i + 1}.jpg",
                title = if (isVideo) "示例视频${i + 1}" else "示例照片${i + 1}",
                type = if (isVideo) "video" else "image",
                mimeType = if (isVideo) "video/mp4" else "image/jpeg",
                size = if (isVideo) 18L * 1024 * 1024 else (1.6f * 1024 * 1024).toLong(),
                sha1 = "demo%040d".format(i + 1),
                sortTime = taken,
                dateTaken = taken,
                duration = if (isVideo) (24 + i * 3).toLong() else 0L,
                width = 4032,
                height = 3024,
                isLivePhoto = i % 6 == 1,
                isFavorite = i % 5 == 0,
                thumbnail = url,
                bigThumbnail = url,
                dateModified = taken - 1000L,
                createTime = taken - 600_000L,
                make = "Xiaomi",
                model = "Xiaomi 14",
                videoCodec = if (isVideo) "H.265" else "",
                videoFrameRate = if (isVideo) "30" else "",
                status = "normal",
                descriptionText = if (i % 3 == 0) "演示模式中的示例描述" else "",
                sourcePackage = "com.micloud.demo",
                isFrontCamera = false,
                geoInfo = if (i % 2 == 0) "示例地点：杭州" else "",
                videoTranscodingStatus = if (isVideo) "completed" else "",
                shareId = "",
            )
        }
    }
}
