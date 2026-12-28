package at.linuxio.noteket.data

import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import at.linuxio.noteket.logic.readClock
import at.linuxio.noteket.logic.readDay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

class Converters {
    @TypeConverter fun day(value: LocalDate?): String? = value?.toString()
    @TypeConverter fun day(value: String?): LocalDate? = value?.let(::readDay)
    @TypeConverter fun clock(value: LocalTime?): String? = value?.toString()
    @TypeConverter fun clock(value: String?): LocalTime? = value?.let(::readClock)
    @TypeConverter fun clocks(value: List<LocalTime>): String = value.joinToString(",")
    @TypeConverter fun clocks(value: String): List<LocalTime> = value.split(',').filter(String::isNotEmpty).map(::readClock)
    @TypeConverter fun numbers(value: List<Int>): String = value.joinToString(",")
    @TypeConverter fun numbers(value: String): List<Int> = value.split(',').filter(String::isNotEmpty).map(String::toInt)
}

enum class Table { PETS, ENTRIES, PLANS, FOODS, DIETS, VETS, ATTACHMENTS }

@Dao
abstract class Tables {
    @Query("SELECT * FROM pet ORDER BY position, id") abstract suspend fun pets(): List<Pet>
    @Query("SELECT * FROM entry ORDER BY date DESC, time IS NULL, time DESC, id DESC") abstract suspend fun entries(): List<Entry>
    @Query("SELECT * FROM `plan` ORDER BY due, dueTime IS NOT NULL, dueTime, id") abstract suspend fun plans(): List<Plan>
    @Query("SELECT * FROM food ORDER BY name COLLATE NOCASE, id") abstract suspend fun foods(): List<Food>
    @Query("SELECT * FROM diet ORDER BY since DESC, id DESC") abstract suspend fun diets(): List<Diet>
    @Query("SELECT * FROM vet ORDER BY name COLLATE NOCASE, id") abstract suspend fun vets(): List<Vet>
    @Query("SELECT * FROM attachment ORDER BY id") abstract suspend fun attachments(): List<Attachment>

    /** One transaction, so that the parts belong together. */
    @Transaction
    open suspend fun library() = Library(pets(), entries(), plans(), foods(), diets(), vets(), attachments())

    /** The same if nothing but [changed] is another than in [old]: only that is read. */
    @Transaction
    open suspend fun library(old: Library, changed: Set<Table>) = Library(
        if (Table.PETS in changed) pets() else old.pets, if (Table.ENTRIES in changed) entries() else old.entries, if (Table.PLANS in changed) plans() else old.plans,
        if (Table.FOODS in changed) foods() else old.foods, if (Table.DIETS in changed) diets() else old.diets, if (Table.VETS in changed) vets() else old.vets,
        if (Table.ATTACHMENTS in changed) attachments() else old.attachments,
    )

    @Upsert abstract suspend fun put(pet: Pet): Long
    @Upsert abstract suspend fun put(entry: Entry): Long
    @Upsert abstract suspend fun put(plan: Plan): Long
    @Upsert abstract suspend fun put(food: Food): Long
    @Upsert abstract suspend fun put(diet: Diet): Long
    @Upsert abstract suspend fun put(vet: Vet): Long
    @Upsert abstract suspend fun put(attachment: Attachment): Long

    @Upsert abstract suspend fun putPets(all: List<Pet>)
    @Upsert abstract suspend fun putEntries(all: List<Entry>)
    @Upsert abstract suspend fun putPlans(all: List<Plan>)
    @Upsert abstract suspend fun putFoods(all: List<Food>)
    @Upsert abstract suspend fun putDiets(all: List<Diet>)
    @Upsert abstract suspend fun putVets(all: List<Vet>)
    @Upsert abstract suspend fun putAttachments(all: List<Attachment>)

    @Delete abstract suspend fun removePets(all: List<Pet>)
    @Delete abstract suspend fun removeEntries(all: List<Entry>)
    @Delete abstract suspend fun removePlans(all: List<Plan>)
    @Delete abstract suspend fun removeFoods(all: List<Food>)
    @Delete abstract suspend fun removeDiets(all: List<Diet>)
    @Delete abstract suspend fun removeVets(all: List<Vet>)
    @Delete abstract suspend fun removeAttachments(all: List<Attachment>)

    /** Puts back or takes away several things at once. */
    @Transaction
    open suspend fun put(some: Library) {
        putPets(some.pets)
        putEntries(some.entries)
        putPlans(some.plans)
        putFoods(some.foods)
        putDiets(some.diets)
        putVets(some.vets)
        putAttachments(some.attachments)
    }

    @Transaction
    open suspend fun remove(some: Library) {
        removePets(some.pets)
        removeEntries(some.entries)
        removePlans(some.plans)
        removeFoods(some.foods)
        removeDiets(some.diets)
        removeVets(some.vets)
        removeAttachments(some.attachments)
    }

    /** What a backup holds takes the place of everything, or nothing changes. */
    @Transaction
    open suspend fun replace(all: Library) {
        remove(library())
        put(all)
    }
}

@Database(
    entities = [Pet::class, Entry::class, Plan::class, Food::class, Diet::class, Vet::class, Attachment::class],
    version = 1,
)
@TypeConverters(Converters::class)
@ConstructedBy(DbMaker::class)
abstract class Db : RoomDatabase() {
    abstract fun tables(): Tables

    companion object {
        const val NAME = "noteket.db"
    }
}

/** Room writes it for each kind of phone. */
@Suppress("KotlinNoActualForExpect")
expect object DbMaker : RoomDatabaseConstructor<Db> {
    override fun initialize(): Db
}

/** One transaction: all of [work] or nothing. */
expect suspend fun <T> Db.whole(work: suspend () -> T): T

/** What the database says went wrong, e.g. that the disk is full; null if [e] did not come from it. */
expect fun databaseTrouble(e: Exception): String?
