package com.micloud.gallery.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object PhotoCache {
    private fun file(context: Context): File = File(context.applicationContext.filesDir, "photo_cache.json")

    fun save(context: Context, photos: List<Photo>, albums: List<Album>) {
        runCatching {
            val root = JSONObject()
            val pa = JSONArray()
            photos.forEach { p ->
                pa.put(JSONObject().apply {
                    put("id", p.id); put("albumId", p.albumId); put("fileName", p.fileName)
                    put("title", p.title); put("type", p.type); put("mimeType", p.mimeType)
                    put("size", p.size); put("sha1", p.sha1); put("sortTime", p.sortTime)
                    put("dateTaken", p.dateTaken); put("duration", p.duration); put("width", p.width)
                    put("height", p.height); put("isLivePhoto", p.isLivePhoto); put("isFavorite", p.isFavorite)
                    put("thumbnail", p.thumbnail ?: ""); put("bigThumbnail", p.bigThumbnail ?: "")
                    put("dateModified", p.dateModified); put("createTime", p.createTime)
                    put("make", p.make); put("model", p.model); put("videoCodec", p.videoCodec)
                    put("videoFrameRate", p.videoFrameRate); put("status", p.status)
                    put("descriptionText", p.descriptionText); put("sourcePackage", p.sourcePackage)
                    put("isFrontCamera", p.isFrontCamera); put("geoInfo", p.geoInfo)
                    put("videoTranscodingStatus", p.videoTranscodingStatus); put("shareId", p.shareId)
                })
            }
            val aa = JSONArray()
            albums.forEach { a ->
                aa.put(JSONObject().apply {
                    put("id", a.id); put("name", a.name); put("mediaCount", a.mediaCount)
                    put("thumbnail", a.thumbnail ?: ""); put("updatedAt", a.updatedAt)
                })
            }
            root.put("photos", pa).put("albums", aa)
            val tmp = File(file(context).parentFile, "photo_cache.json.tmp")
            tmp.writeText(root.toString())
            if (file(context).exists()) file(context).delete()
            tmp.renameTo(file(context))
        }
    }

    fun loadPhotos(context: Context): List<Photo> = runCatching {
        val root = JSONObject(file(context).readText())
        val arr = root.optJSONArray("photos") ?: return@runCatching emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Photo(
                id = o.optString("id"),
                albumId = o.optString("albumId"),
                fileName = o.optString("fileName"),
                title = o.optString("title"),
                type = o.optString("type"),
                mimeType = o.optString("mimeType"),
                size = o.optLong("size"),
                sha1 = o.optString("sha1"),
                sortTime = o.optLong("sortTime"),
                dateTaken = o.optLong("dateTaken"),
                duration = o.optLong("duration"),
                width = o.optInt("width"),
                height = o.optInt("height"),
                isLivePhoto = o.optBoolean("isLivePhoto"),
                isFavorite = o.optBoolean("isFavorite"),
                thumbnail = o.optString("thumbnail").ifBlank { null },
                bigThumbnail = o.optString("bigThumbnail").ifBlank { null },
                dateModified = o.optLong("dateModified"),
                createTime = o.optLong("createTime"),
                make = o.optString("make"),
                model = o.optString("model"),
                videoCodec = o.optString("videoCodec"),
                videoFrameRate = o.optString("videoFrameRate"),
                status = o.optString("status"),
                descriptionText = o.optString("descriptionText"),
                sourcePackage = o.optString("sourcePackage"),
                isFrontCamera = o.optBoolean("isFrontCamera"),
                geoInfo = o.optString("geoInfo"),
                videoTranscodingStatus = o.optString("videoTranscodingStatus"),
                shareId = o.optString("shareId"),
            )
        }
    }.getOrDefault(emptyList())

    fun loadAlbums(context: Context): List<Album> = runCatching {
        val root = JSONObject(file(context).readText())
        val arr = root.optJSONArray("albums") ?: return@runCatching emptyList()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Album(
                id = o.optString("id"),
                name = o.optString("name"),
                mediaCount = o.optInt("mediaCount"),
                thumbnail = o.optString("thumbnail").ifBlank { null },
                updatedAt = o.optLong("updatedAt"),
            )
        }
    }.getOrDefault(emptyList())

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
