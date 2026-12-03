export default function Home() {
  return <main className="home">
    <section className="home-hero">
      <div className="home-copy">
        <p className="kicker">한 사람의 선곡에서, 다음 사람의 이야기로</p>
        <h1>음악을 듣는<br/><em>새로운 순서.</em></h1>
        <p className="lead">각자 한 곡씩 가져와 함께 듣고 이야기하세요. 첫 곡은 우연이 고르고, 그다음 곡은 사람이 고릅니다.</p>
        <div className="actions"><a className="button primary" href="/rooms/new">모임 만들기 <span aria-hidden="true">↗</span></a><a className="text-link" href="#join">초대받으셨나요? <span aria-hidden="true">↗</span></a></div>
        <p className="home-fine">로그인 없이 시작하는, 2~10명의 작은 음악 모임</p>
      </div>
      <div className="home-art" aria-label="버드랜드 클럽 모임 진행 방식">
        <div className="art-top"><span>BIRDLAND CLUB</span><span>LISTENING SESSION / 01</span></div>
        <div className="art-main"><div className="art-circle"><span>B</span></div><p>LISTEN<br/>PASS IT<br/>ON.</p></div>
        <div className="art-bottom"><span>첫 곡은 우연히</span><span>다음 곡은 당신이</span></div>
      </div>
    </section>
    <section className="how"><div><p className="kicker">모임의 흐름</p><h2>플레이리스트보다<br/>오래 남는 이야기.</h2></div><div className="how-list"><p><strong>01</strong><span><b>한 곡씩 준비</b>주제에 맞는 곡과 그 이유를 비공개로 제출합니다.</span></p><p><strong>02</strong><span><b>함께 듣고 말하기</b>첫 곡을 무작위로 정하고, 선곡자의 이야기를 듣습니다.</span></p><p><strong>03</strong><span><b>다음 사람에게 건네기</b>현재 선곡자가 아직 듣지 않은 곡 중 다음 곡을 고릅니다.</span></p></div></section>
    <section id="join" className="join-help"><div><p className="kicker">초대 링크가 있다면</p><h2>당신의 한 곡을<br/>들려주세요.</h2></div><p>모임장이 보낸 링크를 열고 닉네임으로 입장하면 됩니다. 준비한 곡은 모임이 시작될 때까지 다른 사람에게 보이지 않습니다.</p></section>
  </main>;
}
