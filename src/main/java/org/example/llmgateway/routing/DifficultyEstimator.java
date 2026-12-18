package org.example.llmgateway.routing;

import static java.util.regex.Pattern.CASE_INSENSITIVE;
import static java.util.regex.Pattern.MULTILINE;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Judges from its wording whether a prompt needs a powerful model. Signals add up, and from {@link #HARD_FROM} points
 * a prompt counts as hard. The rules know English only; prompts in other languages count as easy unless they contain
 * code, formulas or a lot of text.
 */
class DifficultyEstimator {

    private static final int HARD_FROM = 2;
    private static final int LONG_PROMPT = 1500;
    private static final int DETAILED_PROMPT = 300;

    /** Only the start of a prompt is searched, because some patterns get very slow on huge repetitive texts. */
    private static final int SEARCHED_LENGTH = 4000;

    private record Signal(String name, int points, Pattern pattern) {

        private Signal(String name, int points, String regex) {
            this(name, points, Pattern.compile(regex, CASE_INSENSITIVE | MULTILINE));
        }
    }

    /** Chores that a small model does well, whatever the text they are applied to is about. */
    private static final Signal SIMPLE_TASK = new Signal("simple task", -3,
            "^\\s*(please |can you |could you )?(translate|summari[sz]e|rephrase|reword|proofread|spell|classify|extract"
                    + "|(fix|correct|check) the (spelling|grammar|typos?))\\b");

    private static final List<Signal> SIGNALS = List.of(
            SIMPLE_TASK,
            new Signal("code", 2, "```|[;{}]\\s*$|^\\s*(def|class|public|private|function|import|#include)\\b.*[:({;]"
                    + "|=>\\s*[{(]|\\bselect\\b.+\\bfrom\\b"),
            new Signal("debugging", 2, "\\b(debug|deadlocks?|race conditions?|memory leaks?|stack ?trace|root cause"
                    + "|\\w+(Exception|Error)\\b|find the bug|track down|diagnose|what (is|could be) (causing|going on))"),
            new Signal("reasoning", 2, "\\b(prove|proof|derive|infinitely many|step by step|show your (reasoning|work)"
                    + "|trade-?offs?|argue|arguments (for|against)|pros and cons)\\b"),
            new Signal("analysis", 2, "\\b(analy[sz]e|evaluate|critique|review this|assess|compare)\\b"),
            new Signal("design", 2, "\\b(architect(ure)?|refactor|optimi[sz]e|migrate|migration|strategy|roadmap"
                    + "|business plan|design (a|an|the|me)|(training|project) plan)\\b"),
            new Signal("maths", 2, "\\b(integral|derivative of|probability|theorem|solve for|equations?|permutations?"
                    + "|combinations?|how many ways)\\b|\\b\\d*[a-z]\\s*[+*/^-]\\s*\\d*[a-z]?\\s*=|[a-z]\\^\\d"),
            new Signal("programming", 2, "\\b(implement|build|write|create|develop)\\b.{0,40}\\b(function|class|program"
                    + "|script|algorithm|parser|quer(y|ies)|regex|regular expression|api|service|cache|pool|server"
                    + "|compiler|component)\\b"),
            new Signal("open question", 1, "\\b(how (should|would) (we|i|you)|should (we|i)\\b|what else|why does"
                    + "|why is)\\b"),
            new Signal("constraints", 1, "\\b(must|without|at most|at least|only if|while (we|keeping)|constraints?)\\b"));

    private static final Pattern NUMBER = Pattern.compile("\\b\\d+([.,:]\\d+)*\\b");
    private static final Pattern SENTENCE = Pattern.compile("[.?!](\\s|$)");

    Difficulty estimate(String prompt) {
        String start = prompt.substring(0, Math.min(prompt.length(), SEARCHED_LENGTH));
        int points = 0;
        List<String> signals = new ArrayList<>();
        for (Signal signal : SIGNALS) {
            if (signal.pattern().matcher(start).find()) {
                points += signal.points();
                signals.add(signal.name());
            }
        }
        if (prompt.length() >= LONG_PROMPT) {
            points += 2;
            signals.add("long");
        } else if (prompt.length() >= DETAILED_PROMPT) {
            points += 1;
            signals.add("detailed");
        }
        // Several quantities in several sentences are usually a problem to work out.
        if (count(NUMBER, start) >= 3 && count(SENTENCE, start) >= 2) {
            points += 2;
            signals.add("word problem");
        }
        return new Difficulty(points >= HARD_FROM, signals);
    }

    private static long count(Pattern pattern, String text) {
        return pattern.matcher(text).results().count();
    }
}
