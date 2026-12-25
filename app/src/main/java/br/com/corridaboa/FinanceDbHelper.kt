package br.com.corridaboa

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Banco de dados SQLite local responsável por armazenar lançamentos financeiros diários do motorista.
 */
class FinanceDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        const val DB_NAME = "corcer_finances.db"
        const val DB_VERSION = 1
        const val TABLE_DAILY = "daily_records"

        const val COL_DATE = "date"
        const val COL_UBER = "uber_amount"
        const val COL_99 = "app99_amount"
        const val COL_FUEL_LITERS = "fuel_liters"
        const val COL_FUEL_PRICE = "fuel_price_per_liter"
        const val COL_FUEL_TOTAL = "fuel_total"
        const val COL_FUEL_TYPE = "fuel_type"
        const val COL_OTHER_EXP = "other_expenses"
        const val COL_GOAL = "daily_goal"
        const val COL_NOTES = "notes"
    }

    /** Cria a tabela principal de registros diários caso ainda não exista. */
    override fun onCreate(db: SQLiteDatabase) {
        val createSql = """
            CREATE TABLE IF NOT EXISTS $TABLE_DAILY (
                $COL_DATE TEXT PRIMARY KEY,
                $COL_UBER REAL DEFAULT 0,
                $COL_99 REAL DEFAULT 0,
                $COL_FUEL_LITERS REAL DEFAULT 0,
                $COL_FUEL_PRICE REAL DEFAULT 0,
                $COL_FUEL_TOTAL REAL DEFAULT 0,
                $COL_FUEL_TYPE TEXT DEFAULT 'Gasolina',
                $COL_OTHER_EXP REAL DEFAULT 0,
                $COL_GOAL REAL DEFAULT 200,
                $COL_NOTES TEXT DEFAULT ''
            )
        """.trimIndent()
        db.execSQL(createSql)
    }

    /** Garante migrações futuras não destrutivas preservando todos os registros financeiros já gravados. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    /** Converte um [DailyRecord] para [ContentValues] compatível com inserção/atualização no SQLite. */
    private fun DailyRecord.toContentValues() = ContentValues().apply {
        put(COL_DATE, date)
        put(COL_UBER, uberAmount)
        put(COL_99, app99Amount)
        put(COL_FUEL_LITERS, fuelLiters)
        put(COL_FUEL_PRICE, fuelPricePerLiter)
        put(COL_FUEL_TOTAL, fuelTotal)
        put(COL_FUEL_TYPE, fuelType)
        put(COL_OTHER_EXP, otherExpenses)
        put(COL_GOAL, dailyGoal)
        put(COL_NOTES, notes)
    }

    /** Constrói um [DailyRecord] a partir da posição atual de um [Cursor] SQLite. */
    private fun Cursor.toDailyRecord(): DailyRecord = DailyRecord(
        date = getString(getColumnIndexOrThrow(COL_DATE)),
        uberAmount = getDouble(getColumnIndexOrThrow(COL_UBER)),
        app99Amount = getDouble(getColumnIndexOrThrow(COL_99)),
        fuelLiters = getDouble(getColumnIndexOrThrow(COL_FUEL_LITERS)),
        fuelPricePerLiter = getDouble(getColumnIndexOrThrow(COL_FUEL_PRICE)),
        fuelTotal = getDouble(getColumnIndexOrThrow(COL_FUEL_TOTAL)),
        fuelType = getString(getColumnIndexOrThrow(COL_FUEL_TYPE)) ?: FuelType.GASOLINA.label,
        otherExpenses = getDouble(getColumnIndexOrThrow(COL_OTHER_EXP)),
        dailyGoal = getDouble(getColumnIndexOrThrow(COL_GOAL)),
        notes = getString(getColumnIndexOrThrow(COL_NOTES)) ?: ""
    )

    /** Insere ou substitui o registro financeiro de um único dia. */
    fun upsertRecord(record: DailyRecord): Boolean {
        val db = writableDatabase
        val rows = db.insertWithOnConflict(TABLE_DAILY, null, record.toContentValues(), SQLiteDatabase.CONFLICT_REPLACE)
        return rows != -1L
    }

    /** Salva múltiplos registros dentro de uma única transação SQLite atômica. */
    fun upsertRecordsAtomic(records: List<DailyRecord>): Boolean {
        if (records.isEmpty()) return true
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (record in records) {
                val rows = db.insertWithOnConflict(TABLE_DAILY, null, record.toContentValues(), SQLiteDatabase.CONFLICT_REPLACE)
                if (rows == -1L) return false
            }
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    /** Busca o registro de uma data ISO ou retorna um [DailyRecord] zerado caso não haja lançamento. */
    fun getRecord(date: String): DailyRecord {
        val db = readableDatabase
        db.query(TABLE_DAILY, null, "$COL_DATE = ?", arrayOf(date), null, null, null).use {
            if (it.moveToFirst()) return it.toDailyRecord()
        }
        return DailyRecord(date = date)
    }

    /** Retorna os registros correspondentes à lista de datas informada, mantendo a mesma ordem das datas. */
    fun getRecordsForDates(dates: List<String>): List<DailyRecord> {
        if (dates.isEmpty()) return emptyList()
        val map = HashMap<String, DailyRecord>()
        val placeholders = dates.joinToString(",") { "?" }
        readableDatabase.query(TABLE_DAILY, null, "$COL_DATE IN ($placeholders)", dates.toTypedArray(), null, null, null).use {
            while (it.moveToNext()) {
                val record = it.toDailyRecord()
                map[record.date] = record
            }
        }
        return dates.map { map[it] ?: DailyRecord(date = it) }
    }

    /** Lista em ordem cronológica todos os registros pertencentes ao mês `"YYYY-MM"`. */
    fun getMonthSummary(yearMonth: String): List<DailyRecord> {
        val list = ArrayList<DailyRecord>()
        readableDatabase.query(TABLE_DAILY, null, "$COL_DATE LIKE ?", arrayOf("$yearMonth%"), null, null, "$COL_DATE ASC").use {
            while (it.moveToNext()) {
                list.add(it.toDailyRecord())
            }
        }
        return list
    }

    /**
     * Remove permanentemente todos os registros financeiros armazenados no banco SQLite local.
     *
     * @return Quantidade de registros diários excluídos.
     */
    fun deleteAllRecords(): Int = writableDatabase.delete(TABLE_DAILY, null, null)
}
