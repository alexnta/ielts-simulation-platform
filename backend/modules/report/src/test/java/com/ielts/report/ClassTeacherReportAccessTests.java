package com.ielts.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ielts.contracts.*;
import com.ielts.report.infrastructure.ReportService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

class ClassTeacherReportAccessTests {
    private final ReportService reports = mock(ReportService.class);
    private final AttemptAccessPolicy ownAccess = mock(AttemptAccessPolicy.class);
    private final ClassroomAccess classes = mock(ClassroomAccess.class);
    private final ReportController controller = new ReportController(reports, ownAccess,
            mock(AttemptCandidateDirectory.class), mock(ClassroomMembership.class), classes);
    private final UUID user = UUID.randomUUID();
    private final UUID attempt = UUID.randomUUID();
    private final ClassActor actor = new ClassActor("Candidate", user, false);
    private final UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
            new CandidatePrincipal(user, "teacher@example.test", "Teacher"), null, List.of());

    @Test void unrelatedCandidateCannotReadOrExportAnotherReport() {
        when(classes.reviewableAttempts(actor)).thenReturn(Set.of());
        assertThat(controller.report(attempt, auth).getStatusCode().value()).isEqualTo(404);
        assertThat(controller.enqueuePdf(attempt, auth).getStatusCode().value()).isEqualTo(404);
        verifyNoInteractions(reports);
    }

    @Test void teacherSeesOnlyAssignedStudentAttempts() {
        when(classes.reviewableAttempts(actor)).thenReturn(Set.of(attempt));
        when(reports.getReport(attempt)).thenReturn(Optional.empty());
        controller.report(attempt, auth);
        verify(reports).getReport(attempt);
    }

    @Test void ownHistorySurvivesClassRemoval() {
        when(ownAccess.mayAccess(attempt, user)).thenReturn(true);
        when(reports.getReport(attempt)).thenReturn(Optional.empty());
        controller.report(attempt, auth);
        verify(reports).getReport(attempt);
        verifyNoInteractions(classes);
    }
}
