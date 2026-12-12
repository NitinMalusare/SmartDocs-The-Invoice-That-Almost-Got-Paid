#!/usr/bin/env bash
# Runs all sample invoices through the REAL AI model (Gemini free tier or Claude) and writes VERIFICATION_LOG.generated.md
# Needs: GEMINI_API_KEY (free) or ANTHROPIC_API_KEY (do not set EXTRACTOR). Uses a throwaway in-memory database.
set -euo pipefail
: "${GEMINI_API_KEY:${ANTHROPIC_API_KEY:?Set GEMINI_API_KEY (free) or ANTHROPIC_API_KEY first}}"
unset EXTRACTOR
mvn -q spring-boot:run -Dspring-boot.run.arguments="--verify=true --spring.main.web-application-type=none --invoice.today=2026-12-10 --spring.datasource.url=jdbc:h2:mem:verify"
