package com.example.demo.dto;

public record VerifyResult(
        boolean sameLocation,
        boolean issueResolved,
        String reason
) {}