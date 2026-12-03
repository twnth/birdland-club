'use client';
import { useEffect,useState } from 'react';
import { useParams,useRouter } from 'next/navigation';
import { request } from '../../../lib/api';
export default function Join() { const {code}=useParams<{code:string}>(); const router=useRouter(); const [room,setRoom]=useState<{topic:string;description?:string;status:string}|null>(null); const [name,setName]=useState(''); const [error,setError]=useState(''); const [busy,setBusy]=useState(false);
  useEffect(()=>{request<{topic:string;description?:string;status:string}>(`/invites/${encodeURIComponent(code)}`).then(setRoom).catch(e=>setError(e.message));},[code]);
  async function submit(e:React.FormEvent){e.preventDefault();setBusy(true);setError('');try{const r=await request<{roomId:string}>('/rooms/join','POST',{inviteCode:code,displayName:name});router.push(`/rooms/${r.roomId}/lobby`);}catch(e){setError((e as Error).message);setBusy(false);}}
  const canJoin=room?.status==='OPEN';
  const statusMessage=!room?'초대 정보를 불러오는 중입니다.':room.status==='SUBMISSIONS_LOCKED'?'모임장이 곡 제출을 마감해 새 참가자를 받을 수 없습니다.':room.status==='LIVE'?'이미 모임이 시작되어 새로 입장할 수 없습니다.':room.status==='FINISHED'?'종료된 모임입니다.':null;
  return <main className="form-page"><div><p className="kicker">모임 초대</p><h1>{room?.topic||'초대 링크 확인 중'}</h1><p className="muted">{room?.description||'좋아하는 곡 한 곡을 준비해 주세요.'}</p></div><form className="form-panel" onSubmit={submit}><h2>함께 듣기</h2><p className="muted">닉네임으로 참여합니다. 곡은 모임 시작 전까지 다른 사람에게 공개되지 않습니다.</p><label>닉네임<input required maxLength={40} value={name} onChange={e=>setName(e.target.value)} placeholder="모임에서 보일 이름" /></label>{statusMessage&&<p className="muted" role="status">{statusMessage}</p>}{error&&<p className="error" role="alert">{error}</p>}<button className="button primary full" disabled={busy||!canJoin}>{busy?'입장 중...':canJoin?'모임 입장하기 ↗':'입장할 수 없음'}</button></form></main>;
}
