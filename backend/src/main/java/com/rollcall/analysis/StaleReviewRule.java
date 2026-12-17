package com.rollcall.analysis;

import com.rollcall.analysis.FlagEvaluationContext.OpenPrSnapshot;
import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import com.rollcall.analysis.FlagsDtos.FlagSeverity;
import com.rollcall.analysis.FlagsDtos.FlagSubject;
import com.rollcall.analysis.FlagsDtos.FlagSubjectType;
import com.rollcall.report.ReadApiDtos.PrRef;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class StaleReviewRule implements FlagRule {

    @Override
    public FlagRuleType ruleType() {
        return FlagRuleType.STALE_REVIEW;
    }

    @Override
    public List<FlagItem> evaluate(FlagEvaluationContext ctx) {
        int thresholdDays = ctx.settings().staleReviewDays();
        Instant cutoff = ctx.now().minus(thresholdDays, ChronoUnit.DAYS);
        Instant highCutoff = ctx.now().minus(thresholdDays * 2L, ChronoUnit.DAYS);

        List<FlagItem> flags = new ArrayList<>();
        for (OpenPrSnapshot pr : ctx.openPrs()) {
            if (ctx.latestReviewByPr().containsKey(pr.id())) {
                continue;
            }
            if (!pr.updatedAt().isAfter(cutoff)) {
                FlagSeverity severity = !pr.updatedAt().isAfter(highCutoff)
                        ? FlagSeverity.HIGH
                        : FlagSeverity.MEDIUM;
                long daysWaiting = Math.max(thresholdDays, ChronoUnit.DAYS.between(pr.updatedAt(), ctx.now()));
                flags.add(new FlagItem(
                        ruleType().name(),
                        severity.name(),
                        pr.repo(),
                        new FlagSubject(FlagSubjectType.PR, "pr:" + pr.id(), "#" + pr.number() + " " + pr.title()),
                        pr.updatedAt(),
                        "Awaiting first review for " + daysWaiting + " days",
                        new PrRef(pr.id(), pr.number()),
                        false
                ));
            }
        }
        return flags;
    }
}
