package org.munika.assignment.data.db.repository

import java.nio.file.Path
import org.jetbrains.exposed.v1.jdbc.Database
import org.munika.assignment.data.db.DatabaseFactory
import org.munika.assignment.data.excel.MymunSnapshotRepository
import org.munika.assignment.domain.repository.AssignmentRepository
import org.munika.assignment.domain.repository.ConferenceCatalogRepository
import org.munika.assignment.domain.repository.ConferenceRepository
import org.munika.assignment.domain.repository.DelegateRepository
import org.munika.assignment.domain.repository.MymunUpdateRepository
import org.munika.assignment.domain.repository.QuestionRepository
import org.munika.assignment.domain.repository.ReservationRepository

/** SQLite persistence for one database, composed from independent conference capabilities. */
class ConferenceRepositoryImpl private constructor(database: ConferenceDatabase) :
    ConferenceRepository,
    ConferenceCatalogRepository by SqliteConferenceCatalogRepository(database),
    AssignmentRepository by SqliteAssignmentRepository(database),
    DelegateRepository by SqliteDelegateRepository(database),
    ReservationRepository by SqliteReservationRepository(database),
    QuestionRepository by SqliteQuestionRepository(database),
    MymunUpdateRepository by SqliteMymunUpdateRepository(database),
    MymunSnapshotRepository by SqliteMymunSnapshotRepository(database) {
    constructor() : this(DatabaseFactory.connect())

    constructor(database: Database) : this(ConferenceDatabase(database))

    constructor(databasePath: Path) : this(DatabaseFactory.connect(databasePath))
}
