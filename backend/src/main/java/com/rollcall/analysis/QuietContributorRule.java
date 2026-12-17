package com.rollcall.analysis;

import com.rollcall.analysis.FlagEvaluationContext.ContributorActivitySnapshot;
import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import com.rollcall.analysis.FlagsDtos.FlagSeverity;
import com.rollcall.analysis.FlagsDtos.FlagSubject;
import com.rollcall.analysis.FlagsDtos.FlagSubjectType;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class QuietContributorRule implements FlagRule {

    @Override
    public FlagRuleType ruleType() {
        return FlagRuleType.QUIET_CONTRIBUTOR;
    }

    @Override
    public List<FlagItem> evaluate(FlagEvaluationContext ctx) {
        if (!ctx.pmView()) {
            return List.of();
        }
        int quietDays = ctx.settings().quietDays();
        Instant quietCutoff = ctx.now().minus(quietDays, ChronoUnit.DAYS);
        Instant priorWindowStart = ctx.now().minus(30, ChronoUnit.DAYS);

        List<FlagItem> flags = new ArrayList<>();
        for (ContributorActivitySnapshot c : ctx.recentContributors()) {
            if (!c.lastActivityAt().isBefore(priorWindowStart) && !c.lastActivityAt().isAfter(quietCutoff)) {
                long days = Math.max(quietDays, ChronoUnit.DAYS.between(c.lastActivityAt(), ctx.now()));
                flags.add(new FlagItem(
                        ruleType().name(),
                        FlagSeverity.LOW.name(),
                        null,
                        new FlagSubject(FlagSubjectType.CONTRIBUTOR, "contributor:" + c.githubId(), c.login()),
                        c.lastActivityAt(),
                        "No GitHub activity for " + days + " days",
                        null,
                        false
                ));
            }
        }
        return flags;
    }
}
