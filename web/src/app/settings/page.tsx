'use client';
import { useState } from 'react';
import { useRouter } from 'next/navigation';
import { request } from '../../lib/api';

export default function Settings(){
 const router=useRouter();const [code,setCode]=useState('');const [input,setInput]=useState('');const [busy,setBusy]=useState(false);const [error,setError]=useState('');const [message,setMessage]=useState('');
 async function generate(){setBusy(true);setError('');try{const result=await request<{code:string}>('/profile/recovery-code','POST');setCode(result.code);setMessage('한 번 사용할 수 있는 연결 코드가 만들어졌습니다.');}catch(e){setError((e as Error).message);}finally{setBusy(false);}}
 async function link(e:React.FormEvent){e.preventDefault();setBusy(true);setError('');try{await request('/profile/link','POST',{code:input.trim()});setMessage('기기가 연결되었습니다. 내 모임으로 이동합니다.');router.push('/');router.refresh();}catch(e){setError((e as Error).message);}finally{setBusy(false);}}
 async function copy(){try{await navigator.clipboard.writeText(code);setMessage('연결 코드를 복사했습니다.');}catch{setError('복사하지 못했습니다. 코드를 직접 선택해 주세요.');}}
 return <main className="settings-page"><p className="kicker">BIRDLAND CLUB / 기기 연결</p><h1>어디서든<br/>같은 모임으로.</h1><p className="settings-lead">웹과 앱에서 같은 방 목록과 개인 탑스터를 쓰려면 두 기기를 연결하세요. 계정 가입 없이 일회용 코드로 연결할 수 있습니다.</p>{error&&<p className="error" role="alert">{error}</p>}{message&&<p className="topster-message" role="status">{message}</p>}<div className="settings-grid"><section><span className="settings-number">01</span><h2>지금 쓰는 기기에서</h2><p>연결 코드를 만들고 다른 기기에서 입력하세요. 새 코드를 만들면 이전 코드는 사용할 수 없습니다.</p><button className="button primary" disabled={busy} onClick={generate}>연결 코드 만들기 ↗</button>{code&&<div className="recovery-code"><span>일회용 연결 코드</span><strong>{code}</strong><button className="button secondary" onClick={copy}>코드 복사</button></div>}</section><section><span className="settings-number">02</span><h2>새 기기에서</h2><p>첫 기기에서 만든 코드를 입력하면 같은 모임 목록과 개인 탑스터가 표시됩니다.</p><form onSubmit={link}><label htmlFor="link-code">연결 코드</label><input id="link-code" value={input} onChange={e=>setInput(e.target.value)} placeholder="코드 붙여 넣기" autoComplete="off" required/><button className="button secondary" disabled={busy}>이 기기 연결하기 ↗</button></form></section></div><p className="settings-note">연결 코드는 다른 사람과 공유하지 마세요. 코드를 입력한 기기에서는 기존 개인 공간 대신 연결한 공간을 사용합니다.</p></main>;
}
