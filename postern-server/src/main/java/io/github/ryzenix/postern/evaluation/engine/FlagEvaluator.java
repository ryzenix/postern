package io.github.ryzenix.postern.evaluation.engine;

import io.github.ryzenix.postern.evaluation.bucket.Bucketer;
import io.github.ryzenix.postern.evaluation.bucket.SplitPicker;
import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import io.github.ryzenix.postern.evaluation.model.EvaluationResult;
import io.github.ryzenix.postern.evaluation.model.FixedServe;
import io.github.ryzenix.postern.evaluation.model.FlagDefinition;
import io.github.ryzenix.postern.evaluation.model.Reason;
import io.github.ryzenix.postern.evaluation.model.RolloutServe;
import io.github.ryzenix.postern.evaluation.model.Rule;
import io.github.ryzenix.postern.evaluation.model.Serve;
import io.github.ryzenix.postern.evaluation.model.Split;
import java.util.List;
import java.util.Objects;

/**
 * Decides which variation of a flag one user gets. A pure function: no database, no clock, no randomness,
 * no Spring. The same flag and the same user always give the same answer.
 *
 * <p>The chain, in order:
 * <ol>
 *   <li>Flag off: serve the off variation (reason OFF). Rules are not looked at.</li>
 *   <li>Rules in listed order: the first rule whose condition matches decides (reason RULE_MATCH).</li>
 *   <li>Otherwise serve the fallthrough (reason FALLTHROUGH).</li>
 * </ol>
 * Whenever a rule or the fallthrough is a percentage rollout, the user's bucket picks the split.
 */
public final class FlagEvaluator {

    private final Bucketer bucketer;

    public FlagEvaluator(Bucketer bucketer) {
        this.bucketer = Objects.requireNonNull(bucketer, "bucketer");
    }

    public EvaluationResult evaluate(FlagDefinition flag, EvaluationContext context) {
        Objects.requireNonNull(flag, "flag");
        Objects.requireNonNull(context, "context");

        if (!flag.enabled()) {
            return result(flag, flag.offVariationKey(), new Reason.Off());
        }
        for (Rule rule : flag.rules()) {
            if (rule.condition().test(context)) {
                return result(flag, variationFor(rule.serve(), flag, context), new Reason.RuleMatch(rule.id()));
            }
        }
        return result(flag, variationFor(flag.fallthrough(), flag, context), new Reason.Fallthrough());
    }

    private String variationFor(Serve serve, FlagDefinition flag, EvaluationContext context) {
        return switch (serve) {
            case FixedServe fixed -> fixed.variationKey();
            case RolloutServe rollout -> {
                List<Integer> weights = rollout.splits().stream().map(Split::weight).toList();
                int bucket = bucketer.bucket(flag.key(), context.key());
                yield rollout.splits().get(SplitPicker.pickIndex(weights, bucket)).variationKey();
            }
        };
    }

    private static EvaluationResult result(FlagDefinition flag, String variationKey, Reason reason) {
        return new EvaluationResult(variationKey, flag.value(variationKey), reason);
    }
}