export function apiBase() {
  // Keep browser requests on the current origin. Next.js proxies them to the
  // API, which also lets one HTTPS tunnel serve both the web app and API.
  return '';
}
export async function request<T>(path: string, method = 'GET', body?: unknown): Promise<T> {
  let response: Response;
  try { response = await fetch(`${apiBase()}/api/v1${path}`, { method, credentials: 'include', headers: body ? { 'Content-Type': 'application/json' } : {}, body: body ? JSON.stringify(body) : undefined, cache: 'no-store' }); }
  catch { throw new Error('서버에 연결할 수 없습니다. 네트워크를 확인해 주세요.'); }
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.error || '요청을 처리하지 못했습니다.');
  return data as T;
}
export type Participant = { id: string; display_name: string; role: 'HOST' | 'MEMBER' };
export type Track = { id: string; track_title: string; artist_name: string; official_url: string; story_note?: string; submitter?: string; submitter_id?: string };
export type Session = { phase: 'LISTENING' | 'STORY' | 'PICKING_NEXT' | 'COMPLETED'; sequence_number: number; version: number; total: number; current: Track; candidates: Track[] };
export type State = { room: { id: string; topic: string; description?: string; scheduled_at?: string; status: 'OPEN' | 'SUBMISSIONS_LOCKED' | 'LIVE' | 'FINISHED'; max_participants: number; invite_code?: string }; me: Participant; participants: Participant[]; submissionCount: number; mySubmission: Track | null; session?: Session };
