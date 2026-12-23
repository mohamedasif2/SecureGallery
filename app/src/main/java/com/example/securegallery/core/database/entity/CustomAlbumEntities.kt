package com.example.securegallery.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.securegallery.domain.model.CustomAlbum

@Entity(tableName = "custom_albums")
data class CustomAlbumEntity(
    @PrimaryKey
    @ColumnInfo(name = "album_id")
    val albumId: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

@Entity(
    tableName = "custom_album_items",
    primaryKeys = ["album_id", "media_id"],
    indices = [
        Index(value = ["album_id"]),
        Index(value = ["media_id"])
    ]
)
data class CustomAlbumItemEntity(
    @ColumnInfo(name = "album_id")
    val albumId: String,
    @ColumnInfo(name = "media_id")
    val mediaId: Long,
    @ColumnInfo(name = "added_at")
    val addedAt: Long
)

data class CustomAlbumSummaryTuple(
    @ColumnInfo(name = "album_id") val albumId: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "cover_uri") val coverUri: String?
)

fun CustomAlbumSummaryTuple.toDomain(): CustomAlbum = CustomAlbum(
    albumId = albumId,
    name = name,
    createdAt = createdAt,
    itemCount = itemCount,
    coverUri = coverUri
)
