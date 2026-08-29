package com.ielts.candidate.infrastructure;

import com.ielts.security.BearerTokenService;
import org.springframework.stereotype.Service;

@Service
public class CandidateTokenService extends BearerTokenService {

    public CandidateTokenService(CandidateJwtProperties properties) {
        super(properties);
    }
}
