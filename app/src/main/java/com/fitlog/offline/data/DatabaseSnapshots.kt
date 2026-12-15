package com.fitlog.offline.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import java.io.File

/** One Room read/write transaction defines the snapshot; rows are copied with bounded memory.
 * Works on API 26 SQLite, without relying on VACUUM INTO or copying a live WAL database. */
object DatabaseSnapshots {
    suspend fun create(db:FitLogDatabase,file:File,includeDeviceState:Boolean=false)=db.withTransaction {
        check(!file.exists()){"快照目标已存在"};file.parentFile?.mkdirs()
        val source=db.openHelper.writableDatabase
        data class Definition(val type:String,val name:String,val sql:String)
        val definitions=source.query("SELECT type,name,sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' AND name!='android_metadata' ORDER BY CASE type WHEN 'table' THEN 0 ELSE 1 END").use{c->buildList{while(c.moveToNext())add(Definition(c.getString(0),c.getString(1),c.getString(2)))}}
        SQLiteDatabase.openOrCreateDatabase(file,null).use{target->
            target.rawQuery("PRAGMA journal_mode=DELETE",null).use{it.moveToFirst()}
            target.beginTransaction()
            try {
                definitions.filter{it.type=="table"}.forEach{table->
                    target.execSQL(table.sql)
                    if(!includeDeviceState && table.name in setOf("sheets_link","sheets_versions"))return@forEach
                    val name="\"${table.name.replace("\"","\"\"")}\""
                    source.query("SELECT * FROM $name").use{cursor->
                        val columns=cursor.columnNames.joinToString(","){"\"${it.replace("\"","\"\"")}\""}
                        target.compileStatement("INSERT INTO $name ($columns) VALUES (${List(cursor.columnCount){"?"}.joinToString(",")})").use{statement->
                            while(cursor.moveToNext()){
                                statement.clearBindings()
                                repeat(cursor.columnCount){i->when(cursor.getType(i)){
                                    Cursor.FIELD_TYPE_NULL->statement.bindNull(i+1)
                                    Cursor.FIELD_TYPE_INTEGER->statement.bindLong(i+1,cursor.getLong(i))
                                    Cursor.FIELD_TYPE_FLOAT->statement.bindDouble(i+1,cursor.getDouble(i))
                                    Cursor.FIELD_TYPE_BLOB->statement.bindBlob(i+1,cursor.getBlob(i))
                                    else->statement.bindString(i+1,cursor.getString(i))
                                }}
                                statement.executeInsert()
                            }
                        }
                    }
                }
                // Deleted autoincrement IDs must never become reusable in an immutable history.
                source.query("SELECT name FROM sqlite_master WHERE name='sqlite_sequence'").use{exists->if(exists.moveToFirst()){
                    target.execSQL("DELETE FROM sqlite_sequence")
                    source.query("SELECT name,seq FROM sqlite_sequence").use{c->while(c.moveToNext())if(includeDeviceState||c.getString(0)!="sheets_versions")target.execSQL("INSERT INTO sqlite_sequence(name,seq) VALUES(?,?)",arrayOf(c.getString(0),c.getLong(1)))}
                }}
                definitions.filter{it.type!="table"}.forEach{target.execSQL(it.sql)}
                target.version=source.query("PRAGMA user_version").use{it.moveToFirst();it.getInt(0)}
                target.setTransactionSuccessful()
            }finally{target.endTransaction()}
            target.rawQuery("PRAGMA integrity_check",null).use{check(it.moveToFirst()&&it.getString(0)=="ok"){"快照完整性检查失败"}}
        }
    }
}
