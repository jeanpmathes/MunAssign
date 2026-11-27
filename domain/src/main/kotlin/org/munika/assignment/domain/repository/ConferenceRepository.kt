package org.munika.assignment.domain.repository

/** Aggregate persistence contract used by conference storage and application wiring. */
interface ConferenceRepository :
    ConferenceCatalogRepository,
    AssignmentRepository,
    DelegateRepository,
    ReservationRepository,
    QuestionRepository,
    MymunUpdateRepository
