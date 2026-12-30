@file:UseSerializers(DaySerializer::class, ClockSerializer::class)

package at.linuxio.noteket.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import at.linuxio.noteket.logic.readClock
import at.linuxio.noteket.logic.readDay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// Everything the app knows. The same classes are the tables of the database and the contents of a backup, so a backup
// can never lack a field. New fields need a default, because older backups do not have them; and a default never changes,
// because what has its default value is left out of a backup.

object DaySerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("Day", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = readDay(decoder.decodeString())
}

object ClockSerializer : KSerializer<LocalTime> {
    override val descriptor = PrimitiveSerialDescriptor("Clock", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalTime = readClock(decoder.decodeString())
}

/** Stands where a day must be until there is one. */
private val NO_DAY: LocalDate = LocalDate(1970, 1, 1)

enum class Species(val label: String) {
    DOG("Dog"), CAT("Cat"), RABBIT("Rabbit"), GUINEA_PIG("Guinea pig"), HAMSTER("Hamster"), RAT("Rat or mouse"),
    FERRET("Ferret"), BIRD("Bird"), CHICKEN("Chicken"), FISH("Fish"), TURTLE("Turtle or tortoise"), REPTILE("Reptile"),
    AMPHIBIAN("Amphibian"), HORSE("Horse"), OTHER("Other");

    /** Weighed in grams, not in kilograms. */
    val small get() = this in setOf(GUINEA_PIG, HAMSTER, RAT, BIRD, FISH, REPTILE, AMPHIBIAN, TURTLE, FERRET, CHICKEN)
}

enum class Sex(val label: String) { UNKNOWN("Not known"), FEMALE("Female"), MALE("Male") }

/** For how old a dog is in human years: large ones age faster. */
enum class Size(val label: String) { SMALL("Up to 10 kg"), MEDIUM("10 to 25 kg"), LARGE("25 to 45 kg"), GIANT("Over 45 kg") }

@Serializable
@Entity(tableName = "pet")
data class Pet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "",
    val species: Species = Species.DOG,
    /** What it is, if the list of species does not have it. */
    val speciesName: String = "",
    val breed: String = "",
    val sex: Sex = Sex.UNKNOWN,
    val neutered: Boolean = false,
    val birthday: LocalDate? = null,
    /** The birthday is a guess, as with most animals from a shelter. */
    val birthdayGuess: Boolean = false,
    val adopted: LocalDate? = null,
    val died: LocalDate? = null,
    /** Lives somewhere else now. */
    val away: Boolean = false,
    val size: Size? = null,
    val looks: String = "",
    val chip: String = "",
    val tag: String = "",
    val passport: String = "",
    val insurer: String = "",
    val insuranceNumber: String = "",
    val blood: String = "",
    val allergies: String = "",
    val conditions: String = "",
    /** What a sitter should know: habits, fears, where the lead hangs. */
    val habits: String = "",
    val note: String = "",
    val vetId: Long? = null,
    /** Which of the accent colours is its own. */
    val hue: Int = 0,
    /** The name of the picture's file. */
    val photo: String? = null,
    /** What it should weigh, in grams. */
    val weightMin: Double? = null,
    val weightMax: Double? = null,
    val position: Int = 0,
) {
    /** Still here, so that reminders and lists are about it. */
    val present get() = died == null && !away
    val kindOfAnimal get() = if (species == Species.OTHER && speciesName.isNotBlank()) speciesName else species.label
}

/** What an entry or a plan is about. */
enum class Kind(val label: String, val add: String) {
    WEIGHT("Weight", "Weight"),
    VET("Vet visit", "Vet visit"),
    VACCINE("Vaccination", "Vaccination"),
    PARASITE("Parasite control", "Worms, ticks and fleas"),
    MEDICINE("Medicine", "Medicine given"),
    SYMPTOM("Symptom", "Symptom or injury"),
    MEASURE("Measurement", "Measurement"),
    FOOD("Appetite", "Appetite and treats"),
    CARE("Care", "Care and grooming"),
    HEAT("Heat", "Heat"),
    PURCHASE("Purchase", "Purchase"),
    NOTE("Note", "Note or moment"),
}

enum class Measure(val label: String, val unit: String) {
    TEMPERATURE("Temperature", "°C"),
    BREATHS("Breaths at rest", "per minute"),
    PULSE("Heart rate", "per minute"),
    GLUCOSE("Blood sugar", "mg/dl"),
    WATER("Water drunk", "ml"),
    HEIGHT("Height", "cm"),
    LENGTH("Length", "cm"),
    CHEST("Chest", "cm"),
    OTHER("Something else", ""),
}

/** Something that happened. */
@Serializable
@Entity(tableName = "entry", indices = [Index("petId"), Index("date")])
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val petId: Long = 0,
    val kind: Kind = Kind.NOTE,
    val date: LocalDate = NO_DAY,
    val time: LocalTime? = null,
    val title: String = "",
    val note: String = "",
    /** Grams for a weight, and for a measurement what [measure] says. */
    val value: Double? = null,
    val measure: Measure? = null,
    /** Body condition from 1 to 9 for a weight, how bad from 1 to 3 for a symptom, appetite from 1 to 3 for food. */
    val score: Int? = null,
    /** Until when a vaccination protects; when a symptom was gone or a heat was over. */
    val until: LocalDate? = null,
    val dose: String = "",
    val batch: String = "",
    val diagnosis: String = "",
    val treatment: String = "",
    val vetId: Long? = null,
    /** In the smallest unit of the currency, e.g. cents. */
    val cost: Long? = null,
    /** The plan it was ticked off from, or which it has made. */
    val planId: Long? = null,
)

enum class Every(val one: String, val many: String) { DAY("day", "days"), WEEK("week", "weeks"), MONTH("month", "months"), YEAR("year", "years") }

/** Something that is to be done, once or again and again. */
@Serializable
@Entity(tableName = "plan", indices = [Index("petId")])
data class Plan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val petId: Long = 0,
    val kind: Kind = Kind.CARE,
    val title: String = "",
    val note: String = "",
    val dose: String = "",
    /** When it is due next. */
    val due: LocalDate = NO_DAY,
    /** Without a time it is for the whole day. */
    val dueTime: LocalTime? = null,
    /** All times of a day, if there are several. */
    val times: List<@Serializable(with = ClockSerializer::class) LocalTime> = emptyList(),
    /** Every so many [unit]s; 0: once. */
    val every: Int = 0,
    val unit: Every = Every.DAY,
    /** The first day. It keeps "the 31st of the month" what it is. */
    val anchor: LocalDate = NO_DAY,
    /** Counts from the day it was done, not from the day it was due. */
    val fromDone: Boolean = false,
    val last: LocalDate? = null,
    /** So many minutes before it is due the phone says so; 0 is at that time. Empty: never. */
    val before: List<Int> = listOf(0),
    /** Says so again every hour until it is ticked off. */
    val nag: Boolean = false,
    /** How much is left in the package, and how much is taken at a time. */
    val stock: Double? = null,
    val perDose: Double? = null,
    val vetId: Long? = null,
    val paused: Boolean = false,
    /** Over: done, or past its last day. */
    val done: Boolean = false,
) {
    val open get() = !done && !paused
}

enum class FoodType(val label: String) {
    DRY("Dry food"), WET("Wet food"), RAW("Raw food"), COOKED("Home-cooked"), HAY("Hay and greens"), SEEDS("Seeds and grains"),
    LIVE("Live or frozen food"), TREAT("Treats"), SUPPLEMENT("Supplement"), OTHER("Other"),
}

/** Something to eat in the cupboard. Several pets can share it. */
@Serializable
@Entity(tableName = "food")
data class Food(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "",
    val brand: String = "",
    val type: FoodType = FoodType.DRY,
    /** Kilocalories in 100 g. */
    val kcal: Double? = null,
    /** Grams in a package. */
    val pack: Double? = null,
    /** Grams that were there on the morning of [stockDay]. */
    val stock: Double? = null,
    val stockDay: LocalDate? = null,
    val note: String = "",
    /** So many days before it runs out the phone says so; null: never. */
    val warn: Int? = 5,
    /** Never written: its pictures are attachments, as those of everything else. */
    val photo: String? = null,
)

enum class Verdict(val label: String) { LOVES("Loves it"), EATS("Eats it"), REFUSES("Refuses it"), SICK("Does not tolerate it") }

/** Which pet gets how much of which food, and since when. */
@Serializable
@Entity(tableName = "diet", indices = [Index("petId"), Index("foodId")])
data class Diet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val petId: Long = 0,
    val foodId: Long = 0,
    /** Grams a day. */
    val perDay: Double? = null,
    /** When and how, e.g. "half in the morning, half at 18:00". */
    val meals: String = "",
    val since: LocalDate = NO_DAY,
    val until: LocalDate? = null,
    val verdict: Verdict? = null,
    val note: String = "",
)

/** A vet, a clinic, a groomer, a sitter: whom to call. */
@Serializable
@Entity(tableName = "vet")
data class Vet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "",
    val role: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val hours: String = "",
    val note: String = "",
    /** Answers at night and at the weekend. */
    val emergency: Boolean = false,
)

/** What can have pictures. Those that came later than the first two are not known to older versions, see [Library.format]. */
enum class Owner { PET, ENTRY, PLAN, FOOD, VET, QUESTION }

/** A picture or a PDF that belongs to an entry, a plan, a food, a contact or a question, or to the pet itself (its papers). */
@Serializable
@Entity(tableName = "attachment", indices = [Index("ownerId")])
data class Attachment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val owner: Owner = Owner.ENTRY,
    val ownerId: Long = 0,
    /** The name of its file: a random one, never the name of another file. */
    val file: String = "",
    val mime: String = "image/jpeg",
    /** What it was called, for a PDF. */
    val name: String = "",
    val size: Long = 0,
    val sha256: String = "",
    /** When the picture was taken. */
    val day: LocalDate? = null,
) {
    val isImage get() = mime.startsWith("image/")
}

/** Something to ask the vet, written down when it comes to mind. */
@Serializable
@Entity(tableName = "question", indices = [Index("petId")])
data class VetQuestion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val petId: Long = 0,
    val text: String = "",
    /** What the vet said. As long as there is nothing it waits for the next visit. */
    val answer: String = "",
    /** The day it was written down. */
    val noted: LocalDate = NO_DAY,
    val answered: LocalDate? = null,
    /** The visit at which it was answered; none if it was e.g. on the phone. */
    val entryId: Long? = null,
) {
    val open get() = answer.isBlank()
}

/** All of it, as it is at one moment. */
@Serializable
data class Library(
    val pets: List<Pet> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val plans: List<Plan> = emptyList(),
    val foods: List<Food> = emptyList(),
    val diets: List<Diet> = emptyList(),
    val vets: List<Vet> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val questions: List<VetQuestion> = emptyList(),
) {
    val empty get() = pets.isEmpty() && vets.isEmpty() && foods.isEmpty()

    // Looked up again and again while a list is drawn. None of it is part of a backup or counts when two are compared. What
    // follows from the entries or the attachments alone goes on to the next state as long as those are the same, see [like].
    private val petById by lazy { pets.associateBy { it.id } }
    @Transient private var entryById = lazy { entries.associateBy { it.id } }
    @Transient private var entriesByPet = lazy { entries.groupBy { it.petId } }
    @Transient private var filesByOwner = lazy { attachments.groupBy { it.owner to it.ownerId } }
    @Transient private var weightsByPet = lazy {
        entries.filter { it.kind == Kind.WEIGHT && it.value != null }.groupBy { it.petId }.mapValues { (_, all) -> all.sortedWith(compareBy({ it.date }, { it.time }, { it.id })) }
    }

    /** Works all of that out now, beside the screen, so that no page has to. */
    fun ready() = apply { petById; entryById.value; entriesByPet.value; filesByOwner.value; weightsByPet.value }

    /** The same with the lists of [old] where nothing has changed. Whoever compares two states then sees at once what is the same. */
    fun like(old: Library?) = if (old == null) this else Library(
        if (pets == old.pets) old.pets else pets, if (entries == old.entries) old.entries else entries, if (plans == old.plans) old.plans else plans,
        if (foods == old.foods) old.foods else foods, if (diets == old.diets) old.diets else diets, if (vets == old.vets) old.vets else vets,
        if (attachments == old.attachments) old.attachments else attachments, if (questions == old.questions) old.questions else questions,
    ).also {
        if (it.entries === old.entries) {
            it.entryById = old.entryById
            it.entriesByPet = old.entriesByPet
            it.weightsByPet = old.weightsByPet
        }
        if (it.attachments === old.attachments) it.filesByOwner = old.filesByOwner
    }

    fun pet(id: Long?) = petById[id]
    fun entry(id: Long?) = entryById.value[id]
    /** Newest first. */
    fun entriesOf(petId: Long): List<Entry> = entriesByPet.value[petId].orEmpty()
    /** All weights of a pet, oldest first. */
    fun weights(petId: Long): List<Entry> = weightsByPet.value[petId].orEmpty()
    fun plan(id: Long?) = plans.firstOrNull { it.id == id }
    fun food(id: Long?) = foods.firstOrNull { it.id == id }
    fun vet(id: Long?) = vets.firstOrNull { it.id == id }
    fun files(owner: Owner, id: Long): List<Attachment> = filesByOwner.value[owner to id].orEmpty()

    /** The first of them stands for the thing itself in lists. */
    fun cover(owner: Owner, id: Long): Attachment? = files(owner, id).firstOrNull()

    /**
     * Which format of a backup this needs. A version that knows only pictures of pets and entries would take one of a food for
     * one of the entry with the same number, so it must refuse that. Without such a picture it can still read everything.
     */
    val format get() = if (attachments.any { it.owner != Owner.PET && it.owner != Owner.ENTRY }) 2 else 1

    /** Every file something here refers to. */
    fun fileNames(): Set<String> =
        (attachments.map { it.file } + pets.mapNotNull { it.photo } + foods.mapNotNull { it.photo }).toSet()
}
