package com.rollcall.analysis;

import com.rollcall.analysis.FlagEvaluationContext.OpenPrSnapshot;
import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import com.rollcall.analysis.FlagsDtos.FlagSeverity;
import com.rollcall.analysis.FlagsDtos.FlagSubject;
import com.rollcall.analysis.FlagsDtos.FlagSubjectType;
import com.rollcall.report.ReadApiDtos.PrRef;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class LargePrRule implements FlagRule {

    @Override
    public FlagRuleType ruleType() {
        return FlagRuleType.LARGE_PR;
    }

    @Override
    public List<FlagItem> evaluate(FlagEvaluationContext ctx) {
        int threshold = ctx.settings().largePrLines();
        int mediumThreshold = threshold * 2;
        List<FlagItem> flags = new ArrayList<>();
        for (OpenPrSnapshot pr : ctx.openPrs()) {
            int lines = pr.additions() + pr.deletions();
            if (lines >= threshold) {
                FlagSeverity severity = lines >= mediumThreshold ? FlagSeverity.MEDIUM : FlagSeverity.LOW;
                flags.add(new FlagItem(
                        ruleType().name(),
                        severity.name(),
                        pr.repo(),
                        new FlagSubject(FlagSubjectType.PR, "pr:" + pr.id(), "#" + pr.number() + " " + pr.title()),
                        pr.createdAt(),
                        lines + " lines changed (+" + pr.additions() + "/-" + pr.deletions() + ")",
                        new PrRef(pr.id(), pr.number()),
                        false
                ));
            }
        }
        return flags;
    }
}
