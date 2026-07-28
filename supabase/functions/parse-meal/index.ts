// parse-meal — turns free-form Hebrew text into structured nutrition data.
//
// The Claude API key lives only in this function's environment; the mobile app
// never sees it. Supabase verifies the caller's JWT before we run.

import Anthropic from "npm:@anthropic-ai/sdk";
import { corsHeaders, errorResponse, jsonResponse } from "../_shared/cors.ts";
import { MEAL_SCHEMA, SYSTEM_PROMPT } from "./prompt.ts";
import { normalizeParseResult } from "./normalize.ts";

const MODEL = Deno.env.get("CLAUDE_MODEL") ?? "claude-opus-5";
const EFFORT = Deno.env.get("CLAUDE_EFFORT") ?? "medium";

const anthropic = new Anthropic({
  apiKey: Deno.env.get("ANTHROPIC_API_KEY"),
});

interface Turn {
  role: "user" | "assistant";
  content: string;
}

interface RequestBody {
  /** What the user just typed (or dictated). */
  text?: string;
  /**
   * Earlier turns of this same entry, when the user is answering a clarifying
   * question. Empty for a first attempt.
   */
  history?: Turn[];
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }
  if (req.method !== "POST") {
    return errorResponse("Method not allowed", 405);
  }

  let body: RequestBody;
  try {
    body = await req.json();
  } catch {
    return errorResponse("Invalid JSON body");
  }

  const text = (body.text ?? "").trim();
  if (!text) {
    return errorResponse("Missing 'text'");
  }
  if (text.length > 2000) {
    return errorResponse("Text too long");
  }

  // Only the shape we expect — a client can't smuggle in extra roles.
  const history: Turn[] = (body.history ?? [])
    .filter((t) => t && (t.role === "user" || t.role === "assistant"))
    .slice(-6)
    .map((t) => ({ role: t.role, content: String(t.content).slice(0, 2000) }));

  try {
    const response = await anthropic.messages.create({
      model: MODEL,
      max_tokens: 4096,
      system: SYSTEM_PROMPT,
      output_config: {
        effort: EFFORT as "low" | "medium" | "high" | "xhigh" | "max",
        format: { type: "json_schema", schema: MEAL_SCHEMA },
      },
      messages: [...history, { role: "user", content: text }],
    });

    if (response.stop_reason === "refusal") {
      return errorResponse("הבקשה נדחתה. נסה לנסח מחדש מה אכלת.", 422);
    }

    const textBlock = response.content.find((block) => block.type === "text");
    if (!textBlock || textBlock.type !== "text") {
      return errorResponse("Model returned no text content", 502);
    }

    const result = normalizeParseResult(JSON.parse(textBlock.text));
    return jsonResponse(result);
  } catch (err) {
    console.error("parse-meal failed", err);
    return errorResponse("שגיאה בפענוח הארוחה. נסה שוב.", 502);
  }
});
