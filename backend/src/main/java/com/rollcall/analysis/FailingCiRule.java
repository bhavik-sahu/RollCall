package com.rollcall.analysis;

import com.rollcall.analysis.FlagEvaluationContext.LatestCheckRunSnapshot;
import com.rollcall.analysis.FlagEvaluationContext.OpenPrSnapshot;
import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import com.rollcall.analysis.FlagsDtos.FlagSeverity;
import com.rollcall.analysis.FlagsDtos.FlagSubject;
import com.rollcall.analysis.FlagsDtos.FlagSubjectType;
import com.rollcall.report.ReadApiDtos.PrRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class FailingCiRule implements FlagRule {

    private static final Set<String> FAILING_CONCLUSIONS = Set.of("failure", "timed_out", "cancelled");

    @Override
    public FlagRuleType ruleType() {
        return FlagRuleType.FAILING_CI;
    }

    @Override
    public List<FlagItem> evaluate(FlagEvaluationContext ctx) {
        List<FlagItem> flags = new ArrayList<>();
        for (OpenPrSnapshot pr : ctx.openPrs()) {
            if (pr.headSha() == null || pr.headSha().isBlank()) {
                continue;
            }
            List<LatestCheckRunSnapshot> runs = ctx.latestChecksByRepoSha()
                    .getOrDefault(pr.repo().id() + "|" + pr.headSha(), List.of());
            List<String> failingNames = new ArrayList<>();
            Instant since = null;
            for (LatestCheckRunSnapshot cr : runs) {
                String conclusion = cr.conclusion() != null ? cr.conclusion().toLowerCase() : "";
                if (FAILING_CONCLUSIONS.contains(conclusion)) {
                    failingNames.add(cr.name());
                    if (since == null || cr.updatedAt().isBefore(since)) {
                        since = cr.updatedAt();
                    }
                }
            }
            if (!failingNames.isEmpty()) {
                flags.add(new FlagItem(
                        ruleType().name(),
                        FlagSeverity.HIGH.name(),
                        pr.repo(),
                        new FlagSubject(FlagSubjectType.PR, "pr:" + pr.id(), "#" + pr.number() + " " + pr.title()),
                        since,
                        "Failing checks: " + String.join(", ", failingNames),
                        new PrRef(pr.id(), pr.number()),
                        false
                ));
            }
        }
        return flags;
    }
}
