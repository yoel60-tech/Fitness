import Anthropic from "@anthropic-ai/sdk";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { defineSecret } from "firebase-functions/params";
import { MEAL_SCHEMA, PHOTO_SYSTEM_PROMPT } from "./prompt";
import { normalizeParseResult } from "./normalize";
import { jpegBase64 } from "./photoInput";
import { callableOptions, spendQuota } from "./usage";

const anthropicApiKey = defineSecret("ANTHROPIC_API_KEY");

const MODEL = process.env.CLAUDE_VISION_MODEL ?? process.env.CLAUDE_MODEL ?? "claude-opus-5";
const EFFORT = (process.env.CLAUDE_EFFORT ?? "medium") as
  | "low" | "medium" | "high" | "xhigh" | "max";

/**
 * Estimates calories from a photo of a plate. Answers in the same shape as
 * parseMeal, so the app shows it in the same editable preview. The photo is
 * passed on to the model and never stored or logged here.
 */
export const parseMealPhoto = onCall(
  { ...callableOptions, secrets: [anthropicApiKey], timeoutSeconds: 120, maxInstances: 5, memory: "512MiB" },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in first");
    }
    const image = jpegBase64(request.data?.image);
    if (!image) {
      throw new HttpsError("invalid-argument", "התמונה לא תקינה או גדולה מדי.");
    }
    const note = String(request.data?.note ?? "").trim().slice(0, 500);

    await spendQuota(request.auth.uid, "photo");

    const anthropic = new Anthropic({ apiKey: anthropicApiKey.value() });
    try {
      const response = await anthropic.messages.create({
        model: MODEL,
        max_tokens: 8000,
        system: PHOTO_SYSTEM_PROMPT,
        output_config: {
          effort: EFFORT,
          format: { type: "json_schema", schema: MEAL_SCHEMA },
        },
        messages: [
          {
            role: "user",
            content: [
              { type: "image", source: { type: "base64", media_type: "image/jpeg", data: image } },
              { type: "text", text: note ? `הערה מהמשתמש: ${note}` : "מה בצלחת וכמה קלוריות?" },
            ],
          },
        ],
      });

      if (response.stop_reason === "refusal" || response.stop_reason === "max_tokens") {
        throw new HttpsError("invalid-argument", "לא הצלחתי לנתח את התמונה. נסה תמונה אחרת.");
      }
      const textBlock = response.content.find((block) => block.type === "text");
      if (!textBlock || textBlock.type !== "text") {
        throw new HttpsError("internal", "Model returned no text content");
      }
      return normalizeParseResult(JSON.parse(textBlock.text));
    } catch (err) {
      if (err instanceof HttpsError) throw err;
      console.error("parseMealPhoto failed", err instanceof Error ? err.message : err);
      throw new HttpsError("internal", "שגיאה בניתוח התמונה. נסה שוב.");
    }
  },
);
