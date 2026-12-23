import Anthropic from "@anthropic-ai/sdk";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { defineSecret } from "firebase-functions/params";
import { MEAL_SCHEMA, SYSTEM_PROMPT } from "./prompt";
import { normalizeParseResult } from "./normalize";
import { callableOptions, spendQuota } from "./usage";

// The key is stored in Secret Manager, never in the app or in source.
const anthropicApiKey = defineSecret("ANTHROPIC_API_KEY");

const MODEL = process.env.CLAUDE_MODEL ?? "claude-opus-5";
const EFFORT = (process.env.CLAUDE_EFFORT ?? "medium") as
  | "low" | "medium" | "high" | "xhigh" | "max";

interface Turn {
  role: "user" | "assistant";
  content: string;
}

/**
 * Turns free-form Hebrew into structured nutrition data.
 *
 * Callable, so Firebase verifies the caller's ID token before we run and the
 * Claude key stays server-side.
 */
export const parseMeal = onCall(
  { ...callableOptions, secrets: [anthropicApiKey], maxInstances: 10 },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in first");
    }

    const text = String(request.data?.text ?? "").trim();
    if (!text) {
      throw new HttpsError("invalid-argument", "Missing 'text'");
    }
    if (text.length > 2000) {
      throw new HttpsError("invalid-argument", "Text too long");
    }

    // Only the shape we expect — a client can't smuggle in extra roles.
    const history: Turn[] = (Array.isArray(request.data?.history) ? request.data.history : [])
      .filter((t: Turn) => t && (t.role === "user" || t.role === "assistant"))
      .slice(-6)
      .map((t: Turn) => ({ role: t.role, content: String(t.content).slice(0, 2000) }));

    await spendQuota(request.auth.uid, "text");

    const anthropic = new Anthropic({ apiKey: anthropicApiKey.value() });

    try {
      const response = await anthropic.messages.create({
        model: MODEL,
        max_tokens: 4096,
        system: SYSTEM_PROMPT,
        output_config: {
          effort: EFFORT,
          format: { type: "json_schema", schema: MEAL_SCHEMA },
        },
        messages: [...history, { role: "user", content: text }],
      });

      if (response.stop_reason === "refusal") {
        throw new HttpsError(
          "invalid-argument",
          "הבקשה נדחתה. נסה לנסח מחדש מה אכלת.",
        );
      }

      const textBlock = response.content.find((block) => block.type === "text");
      if (!textBlock || textBlock.type !== "text") {
        throw new HttpsError("internal", "Model returned no text content");
      }

      return normalizeParseResult(JSON.parse(textBlock.text));
    } catch (err) {
      if (err instanceof HttpsError) throw err;
      console.error("parseMeal failed", err);
      throw new HttpsError("internal", "שגיאה בפענוח הארוחה. נסה שוב.");
    }
  },
);
