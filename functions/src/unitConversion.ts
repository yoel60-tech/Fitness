import Anthropic from "@anthropic-ai/sdk";
import { defineSecret } from "firebase-functions/params";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { callableOptions, spendQuota } from "./usage";

const MODEL = process.env.CLAUDE_MODEL ?? "claude-opus-5";

const anthropicApiKey = defineSecret("ANTHROPIC_API_KEY");

/**
 * How many of one unit fit in another, for one specific food.
 *
 * Its own function rather than a parseMeal call because the answer has to be
 * *stored*. parseMeal returns calories for a portion, which is the right answer
 * to a different question and is worthless the next time the same cup of the
 * same food is eaten. A ratio is asked once and then belongs to the food.
 *
 * The prompt is deliberately tiny and the output is a single number, so this
 * costs a fraction of a meal parse and only ever runs once per food-and-unit.
 */
const SYSTEM_PROMPT = `You convert cooking measures for a specific food.

Answer only: how many of the target unit equal ONE of the source unit, for the
named food, as ordinarily served in Israel.

Rules:
- Think about the food itself. A cup of watermelon and a cup of rice weigh very
  different amounts; a generic answer is a wrong answer.
- Use ordinary prepared/served state unless the food name says otherwise
  ("אורז" means cooked rice, "אורז יבש" means dry).
- Standard measures: כוס ~240ml, כף ~15ml, כפית ~5ml.
- factor must be a positive number. Never zero, never negative.
- confidence is 0..1. Below 0.5 means you were guessing at a portion you do not
  really know.
- If the two units cannot be converted for this food at all, return factor 0.`;

const CONVERSION_SCHEMA = {
  type: "object",
  properties: {
    factor: {
      type: "number",
      description: "How many of the target unit equal one of the source unit. 0 if impossible.",
    },
    confidence: { type: "number", description: "0..1" },
  },
  required: ["factor", "confidence"],
  additionalProperties: false,
} as const;

/** Below this the answer is a guess, and a stored guess is worse than asking again. */
const MIN_CONFIDENCE = 0.4;

export const unitConversion = onCall(
  { ...callableOptions, secrets: [anthropicApiKey], maxInstances: 5 },
  async (request) => {
    if (!request.auth?.uid) throw new HttpsError("unauthenticated", "Sign in first");

    const food = String(request.data?.food ?? "").trim().slice(0, 200);
    const fromUnit = String(request.data?.fromUnit ?? "").trim().slice(0, 40);
    const toUnit = String(request.data?.toUnit ?? "").trim().slice(0, 40);

    if (!food || !fromUnit || !toUnit) {
      throw new HttpsError("invalid-argument", "Missing 'food', 'fromUnit' or 'toUnit'");
    }
    if (fromUnit === toUnit) return { factor: 1, confidence: 1 };

    await spendQuota(request.auth.uid, "text");

    const anthropic = new Anthropic({ apiKey: anthropicApiKey.value() });

    const response = await anthropic.messages.create({
      model: MODEL,
      max_tokens: 512,
      system: SYSTEM_PROMPT,
      output_config: {
        // A ratio needs no deliberation; the effort belongs in meal parsing.
        effort: "low",
        format: { type: "json_schema", schema: CONVERSION_SCHEMA },
      },
      messages: [
        {
          role: "user",
          content: `Food: ${food}\nOne ${fromUnit} equals how many ${toUnit}?`,
        },
      ],
    });

    const block = response.content.find((c) => c.type === "text");
    if (!block || block.type !== "text") {
      throw new HttpsError("internal", "המרה לא הצליחה. נסה שוב.");
    }

    const parsed = JSON.parse(block.text) as { factor: unknown; confidence: unknown };
    const factor = Number(parsed.factor);
    const confidence = Number(parsed.confidence);

    // A zero or a shrug is returned as a zero factor rather than an error: the
    // caller falls back to asking the user, which is a better outcome than a
    // stored number nobody can see is wrong.
    if (!Number.isFinite(factor) || factor <= 0 || !(confidence >= MIN_CONFIDENCE)) {
      return { factor: 0, confidence: Number.isFinite(confidence) ? confidence : 0 };
    }

    return {
      factor: Math.round(factor * 100) / 100,
      confidence: Math.min(1, Math.max(0, confidence)),
    };
  },
);
