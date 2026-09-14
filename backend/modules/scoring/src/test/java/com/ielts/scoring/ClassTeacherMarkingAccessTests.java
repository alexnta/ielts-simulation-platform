package com.ielts.scoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ielts.contracts.*;
import com.ielts.scoring.infrastructure.WritingMarkingService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class ClassTeacherMarkingAccessTests {
    private final WritingMarkingService marking = mock(WritingMarkingService.class);
    private final ClassroomAccess workspace = mock(ClassroomAccess.class);
    private final ScoringController controller = new ScoringController(marking, mock(ClassroomMembership.class), workspace);
    private final UUID user = UUID.randomUUID();
    private final ClassActor actor = new ClassActor("Candidate", user, false);

    @AfterEach void clearContext() { SecurityContextHolder.clearContext(); }

    private void signIn() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new CandidatePrincipal(user, "teacher@example.test", "Teacher"), null, List.of()));
    }

    @Test void studentCannotOpenMarkOrAnnotateAnyEssay() {
        signIn();
        UUID submission = UUID.randomUUID();
        when(workspace.reviewableAttempts(actor)).thenReturn(Set.of());
        when(marking.attemptIdOf(submission)).thenReturn(Optional.of(UUID.randomUUID()));
        assertThat(controller.get(submission).getStatusCode().value()).isEqualTo(404);
        assertThat(controller.mark(submission, null).getStatusCode().value()).isEqualTo(404);
        assertThat(controller.annotate(submission, null).getStatusCode().value()).isEqualTo(404);
        verify(marking, never()).get(any());
        verify(marking, never()).mark(any(), any(), any());
    }

    @Test void candidateTeacherCannotReadOtherClassPaperEvenIfTheyKnowTheSubmissionId() {
        signIn();
        UUID submission = UUID.randomUUID();
        when(workspace.reviewableAttempts(actor)).thenReturn(Set.of(UUID.randomUUID()));
        when(marking.attemptIdOf(submission)).thenReturn(Optional.of(UUID.randomUUID()));
        assertThat(controller.get(submission).getStatusCode().value()).isEqualTo(404);
        verify(marking, never()).get(any());
    }

    @Test void assignedStudentAttemptReachesTheExistingMarkingReader() {
        signIn();
        UUID submission = UUID.randomUUID();
        UUID attempt = UUID.randomUUID();
        when(workspace.reviewableAttempts(actor)).thenReturn(Set.of(attempt));
        when(marking.attemptIdOf(submission)).thenReturn(Optional.of(attempt));
        when(marking.get(submission)).thenReturn(Optional.empty());
        controller.get(submission);
        verify(marking).get(submission);
    }
    @Test void candidateQueueUsesEmptyAttemptScopeInsteadOfUnrestrictedStaffRead() {
        signIn();
        when(workspace.reviewableAttempts(actor)).thenReturn(Set.of());
        when(marking.getQueuePageForAttempts(null, null, null, Set.of(), 0, 25))
                .thenReturn(new com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueuePage(
                        List.of(), 0, 25, 0, List.of()));
        assertThat(controller.queuePage(null, null, null, 0, 25, null).getStatusCode().value()).isEqualTo(200);
        verify(marking).getQueuePageForAttempts(null, null, null, Set.of(), 0, 25);
        verify(marking, never()).getQueuePage(any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test void classQueueRejectsStudentBeforeReadingSubmissions() {
        signIn();
        UUID classId = UUID.randomUUID();
        assertThat(controller.queuePage(null, null, null, 0, 25, classId).getStatusCode().value()).isEqualTo(404);
        verifyNoInteractions(marking);
    }

    @Test void archivedClassTeacherRetainsHistoricalMarkingScope() {
        signIn();
        UUID classId = UUID.randomUUID();
        Set<UUID> attempts = Set.of(UUID.randomUUID());
        when(workspace.canReview(classId, actor)).thenReturn(true);
        when(workspace.reviewableAttempts(classId, actor)).thenReturn(attempts);
        when(marking.getQueuePageForAttempts(null, null, null, attempts, 0, 25))
                .thenReturn(new com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueuePage(
                        List.of(), 0, 25, 0, List.of()));
        assertThat(controller.queuePage(null, null, null, 0, 25, classId).getStatusCode().value()).isEqualTo(200);
        verify(marking).getQueuePageForAttempts(null, null, null, attempts, 0, 25);
        verify(workspace, never()).canTeach(any(), any());
    }

}
