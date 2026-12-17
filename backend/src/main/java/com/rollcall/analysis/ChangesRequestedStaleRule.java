package com.rollcall.analysis;

import com.rollcall.analysis.FlagEvaluationContext.LatestReviewSnapshot;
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
public class ChangesRequestedStaleRule implements FlagRule {

    @Override
    public FlagRuleType ruleType() {
        return FlagRuleType.CHANGES_REQUESTED_STALE;
    }

    @Override
    public List<FlagItem> evaluate(FlagEvaluationContext ctx) {
        int thresholdDays = ctx.settings().changesRequestedStaleDays();
        Instant cutoff = ctx.now().minus(thresholdDays, ChronoUnit.DAYS);
        List<FlagItem> flags = new ArrayList<>();
        for (OpenPrSnapshot pr : ctx.openPrs()) {
            LatestReviewSnapshot latest = ctx.latestReviewByPr().get(pr.id());
            if (latest != null
                    && "CHANGES_REQUESTED".equals(latest.state())
                    && !pr.updatedAt().isAfter(cutoff)) {
                long days = Math.max(thresholdDays, ChronoUnit.DAYS.between(pr.updatedAt(), ctx.now()));
                flags.add(new FlagItem(
                        ruleType().name(),
                        FlagSeverity.MEDIUM.name(),
                        pr.repo(),
                        new FlagSubject(FlagSubjectType.PR, "pr:" + pr.id(), "#" + pr.number() + " " + pr.title()),
                        pr.updatedAt(),
                        "Changes requested with no update for " + days + " days",
                        new PrRef(pr.id(), pr.number()),
                        false
                ));
            }
        }
        return flags;
    }
}
