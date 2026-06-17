package com.privacyvpn.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.privacyvpn.core.database.dao.AuditLogDao
import com.privacyvpn.core.database.dao.RuleSetDao
import com.privacyvpn.core.database.dao.TrackingDomainDao
import com.privacyvpn.core.database.entity.AuditLogEntry
import com.privacyvpn.core.database.entity.RuleSet
import com.privacyvpn.core.database.entity.TrackingDomain
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean

@Database(
    entities = [
        TrackingDomain::class,
        RuleSet::class,
        AuditLogEntry::class
    ],
    version = 1,
    exportSchema = false
)
abstract class PrivacyDatabase : RoomDatabase() {

    abstract fun trackingDomainDao(): TrackingDomainDao
    abstract fun ruleSetDao(): RuleSetDao
    abstract fun auditLogDao(): AuditLogDao

    companion object {
        private const val DATABASE_NAME = "privacy_vpn_db"
        private val isInitialized = AtomicBoolean(false)

        @Volatile
        private var INSTANCE: PrivacyDatabase? = null

        fun getInstance(context: Context): PrivacyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }

        private fun buildDatabase(context: Context): PrivacyDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                PrivacyDatabase::class.java,
                DATABASE_NAME
            )
                .fallbackToDestructiveMigration()
                .build()
                .also { db ->
                    if (isInitialized.compareAndSet(false, true)) {
                        populateDefaults(db)
                    }
                }
        }

        private fun populateDefaults(db: PrivacyDatabase) {
            Thread {
                try {
                    val dao = db.trackingDomainDao()
                    kotlinx.coroutines.runBlocking {
                        dao.insertAll(
                            TrackingDomain(
                                domain = "google-analytics.com",
                                category = "analytics",
                                isBlocked = false,
                                isMonitored = true
                            ),
                            TrackingDomain(
                                domain = "app-measurement.com",
                                category = "analytics",
                                isBlocked = false,
                                isMonitored = true
                            ),
                            TrackingDomain(
                                domain = "doubleclick.net",
                                category = "advertising",
                                isBlocked = true,
                                isMonitored = true
                            ),
                            TrackingDomain(
                                domain = "googletagmanager.com",
                                category = "analytics",
                                isBlocked = false,
                                isMonitored = true
                            ),
                            TrackingDomain(
                                domain = "adservice.google.com",
                                category = "advertising",
                                isBlocked = true,
                                isMonitored = true
                            ),
                            TrackingDomain(
                                domain = "facebook.com/tr",
                                category = "social",
                                isBlocked = false,
                                isMonitored = true
                            ),
                            TrackingDomain(
                                domain = "amplitude.com",
                                category = "analytics",
                                isBlocked = false,
                                isMonitored = true
                            ),
                            TrackingDomain(
                                domain = "mixpanel.com",
                                category = "analytics",
                                isBlocked = false,
                                isMonitored = true
                            ),
                            TrackingDomain(
                                domain = "segment.io",
                                category = "analytics",
                                isBlocked = false,
                                isMonitored = true
                            )
                        )
                    }
                } catch (_: Exception) {
                }
            }.start()
        }
    }
}
