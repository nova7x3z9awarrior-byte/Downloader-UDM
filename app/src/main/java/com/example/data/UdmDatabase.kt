package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class UdmTypeConverters {
  @TypeConverter fun fromTransferKind(value: TransferKind): String = value.name

  @TypeConverter fun toTransferKind(value: String): TransferKind =
    runCatching { TransferKind.valueOf(value) }.getOrDefault(TransferKind.DIRECT)

  @TypeConverter fun fromTransferStatus(value: TransferStatus): String = value.name

  @TypeConverter fun toTransferStatus(value: String): TransferStatus =
    runCatching { TransferStatus.valueOf(value) }.getOrDefault(TransferStatus.QUEUED)
}

@Database(
  entities = [
    DownloadEntity::class,
    BookmarkEntity::class,
    HistoryEntity::class,
    RecentSearchEntity::class,
    SearchSourceEntity::class,
    FilterListEntity::class,
    SiteRuleEntity::class,
    FeedEntity::class,
    FeedItemEntity::class,
    WatchEntity::class,
    SavedCredentialEntity::class,
    BrowserTabEntity::class
  ],
  version = 1,
  exportSchema = false
)
@TypeConverters(UdmTypeConverters::class)
abstract class UdmDatabase : RoomDatabase() {
  abstract fun downloadDao(): DownloadDao
  abstract fun bookmarkDao(): BookmarkDao
  abstract fun historyDao(): HistoryDao
  abstract fun recentSearchDao(): RecentSearchDao
  abstract fun searchSourceDao(): SearchSourceDao
  abstract fun filterListDao(): FilterListDao
  abstract fun siteRuleDao(): SiteRuleDao
  abstract fun feedDao(): FeedDao
  abstract fun feedItemDao(): FeedItemDao
  abstract fun watchDao(): WatchDao
  abstract fun savedCredentialDao(): SavedCredentialDao
  abstract fun browserTabDao(): BrowserTabDao

  companion object {
    @Volatile private var INSTANCE: UdmDatabase? = null

    fun getInstance(context: Context): UdmDatabase =
      INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
            context.applicationContext,
            UdmDatabase::class.java,
            "udm_database.db"
          )
          .fallbackToDestructiveMigration()
          .build()
          .also { INSTANCE = it }
      }
  }
}
