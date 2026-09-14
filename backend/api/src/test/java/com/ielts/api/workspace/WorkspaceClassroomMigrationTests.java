package com.ielts.api.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Exercises the actual additive migration against pre-workspace persisted rows. */
@Testcontainers
class WorkspaceClassroomMigrationTests {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Test
    void legacyRowsKeepTheirNamespacesAssignmentsAndArchiveState() throws Exception {
        try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V701__classroom_init.sql"));
            UUID classId = UUID.randomUUID();
            // Same UUID in the two pre-existing identity stores must remain two distinct actors.
            UUID sharedId = UUID.randomUUID();
            UUID examId = UUID.randomUUID();
            UUID versionId = UUID.randomUUID();
            try (var insert = connection.prepareStatement("insert into classroom.classes values (?, 'OLDJOIN', 'Legacy class', ?, true, now())")) {
                insert.setObject(1, classId); insert.setObject(2, sharedId); insert.executeUpdate();
            }
            try (var insert = connection.prepareStatement("insert into classroom.class_members values (?, ?, now())")) {
                insert.setObject(1, classId); insert.setObject(2, sharedId); insert.executeUpdate();
            }
            try (var insert = connection.prepareStatement("insert into classroom.class_assignments values (?, ?, ?, now(), ?)")) {
                insert.setObject(1, classId); insert.setObject(2, examId); insert.setObject(3, versionId);
                insert.setObject(4, sharedId); insert.executeUpdate();
            }
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V702__typed_class_workspace.sql"));
            try (var query = connection.createStatement(); var rows = query.executeQuery("select actor_kind, actor_id, role, candidate_id from classroom.class_members order by actor_kind")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("actor_kind")).isEqualTo("Candidate");
                assertThat(rows.getObject("actor_id", UUID.class)).isEqualTo(sharedId);
                assertThat(rows.getString("role")).isEqualTo("Student");
                assertThat(rows.getObject("candidate_id", UUID.class)).isEqualTo(sharedId);
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("actor_kind")).isEqualTo("Staff");
                assertThat(rows.getObject("actor_id", UUID.class)).isEqualTo(sharedId);
                assertThat(rows.getString("role")).isEqualTo("Owner");
                assertThat(rows.getObject("candidate_id")).isNull();
                assertThat(rows.next()).isFalse();
            }
            try (var query = connection.createStatement(); var rows = query.executeQuery("select c.join_code, c.is_archived, a.exam_version_id, a.assigned_by_kind from classroom.classes c join classroom.class_assignments a on a.class_id = c.id")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("join_code")).isEqualTo("OLDJOIN");
                assertThat(rows.getBoolean("is_archived")).isTrue();
                assertThat(rows.getObject("exam_version_id", UUID.class)).isEqualTo(versionId);
                assertThat(rows.getString("assigned_by_kind")).isEqualTo("Staff");
            }
        }
    }
}
