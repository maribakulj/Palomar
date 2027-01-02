"""Code lists of the Library of Congress, as data.

COUNTRY: ISO 3166 (UNIMARC 102, INTERMARC 008/29-30) -> MARC country code, from "UNIMARC to MARC 21 Conversion
Specifications", table 1, completed from the MARC Code List for Countries for the states born after that table.
MARC_COUNTRY, LANGUAGE: the codes of loc.gov/standards/codelists countries.xml and languages.xml (valid ones for languages).
RELATOR: term -> code, from loc.gov/marc/relators/relaterm.html.
CLASS_SCHEME: the codes of loc.gov/standards/sourcelist/classification.html, for MARC 21 084 $2. None is that of the BnF's "Cadre de classement de la
Bibliographie nationale française"; frbnpnav, in the examples of the page of 084, is not in the list."""
COUNTRY = dict(p.split(":") for p in """
ad:an ae:ts af:af ag:aq al:aa am:ai an:na ao:ao aq:ay ar:ag as:as at:au au:at aw:aw az:aj ba:bn bb:bb bd:bg be:be bg:bu bh:ba bi:bd bj:dm bm:bm bn:bx bo:bo
br:bl bs:bf bt:bt bu:br bv:bv bw:bs by:bw bz:bh ca:xxc cc:xb cd:cg cf:cx cg:cf ch:sz ci:iv ck:cw cl:cl cm:cm cn:cc co:ck cr:cr cs:cs ct:cp cu:cu cv:cv cx:xa
cy:cy cz:xr dd:ge de:gw dj:ft dk:dk dm:dq do:dr dz:ae ec:ec ee:er eg:ua eh:ss er:ea es:sp et:et fi:fi fj:fj fk:fk fo:fa fq:fs fr:fr ga:go gb:xxk gd:gd
ge:gs gf:fg gh:gh gi:gi gl:gl gm:gm gn:gv gp:gp gq:eg gr:gr gt:gt gu:gu gw:pg gy:gy hk:hk hm:hm hn:ho hr:ci ht:ht hu:hu hv:uv id:io ie:ie il:is in:ii
io:bi iq:iq ir:ir is:ic it:it jm:jm jo:jo jp:ja jt:ji ke:ke kg:kg kh:cb km:cq kn:xd kp:kn kr:ko kw:ku ky:cj kz:kz la:ls lb:le lc:xk li:lh lk:ce lr:lb
ls:lo lt:li lu:lu lv:lv ly:ly ma:mr mc:mc md:mv me:mo mg:mg mi:xf mk:xn ml:ml mn:mp mo:mh mq:mq mr:mu ms:mj mt:mm mu:mf mv:xc mw:mw mx:mx my:my mz:mz
na:sx nc:nl ne:ng nf:nx ng:nr nl:ne no:no np:np nq:ay nr:nu nt:iy nu:xh nv:uc nz:nz om:mk pa:pn pc:tt pe:pe pf:fp pg:pp ph:ph pi:pf pk:pk pl:pl pm:xl
pn:pc pr:pr ps:wj pt:po pu:up pw:pw py:py re:re rh:rh ro:rm rs:rb ru:ru rw:rw sa:su sb:bp sc:se sd:sj se:sw sg:si sh:xj si:xv sj:sb sk:xo sl:sl sm:sm
sn:sg so:so sr:sr st:sf su:ur sv:es sy:sy sz:sq tc:tc td:cd tg:tg th:th tj:ta tk:tl tl:em tm:tk tn:ti to:to tp:io tr:tu tt:tr tv:tv tw:ch tz:tz ua:un
ug:ug us:xxu uy:uy uz:uz va:vc vc:xm ve:ve vg:vb vi:vi vn:vm vu:nn wf:wf wk:wk ws:ws xv:vp yd:ys ye:ye yu:yu za:sa zm:za zr:cg zw:rh""".split())
MARC_COUNTRY = set("""
aa abc ac aca ae af ag ai air aj ajr aku alu am an ao aq aru as at au aw ay azu ba bb bcc bd be bf bg bh bi bl bm bn bo bp br bs bt bu bv bw bwr bx ca
cau cb cc cd ce cf cg ch ci cj ck cl cm cn co cou cp cq cr cs ctu cu cv cw cx cy cz dcu deu dk dm dq dr ea ec eg em enk er err es et fa fg fi fj fk
flu fm fp fr fs ft gau gb gd ge gg gh gi gl gm gn go gp gr gs gsr gt gu gv gw gy gz hiu hk hm ho ht hu iau ic idu ie ii ilu im inu io iq ir is it iu
iv iw iy ja je ji jm jn jo ke kg kgr kn ko ksu ku kv kyu kz kzr lau lb le lh li lir ln lo ls lu lv lvr ly mau mbc mc mdu meu mf mg mh miu mj mk ml mm
mnu mo mou mp mq mr msu mtu mu mv mvr mw mx my mz na nbu ncu ndu ne nfc ng nhu nik nju nkc nl nm nmu nn no np nq nr nsc ntc nu nuc nvu nw nx nyu nz
ohu oku onc oru ot pau pc pe pf pg ph pic pk pl pn po pp pr pt pw py qa qea quc rb re rh riu rm ru rur rw ry sa sb sc scu sd sdu se sf sg sh si sj sk
sl sm sn snc so sp sq sr ss st stk su sv sw sx sy sz ta tar tc tg th ti tk tkr tl tma tnu to tr ts tt tu tv txu tz ua uc ug ui uik uk un unr up ur us
utu uv uy uz uzr vau vb vc ve vi vm vn vp vra vs vtu wau wb wea wf wiu wj wk wlk ws wvu wyu xa xb xc xd xe xf xga xh xi xj xk xl xm xn xna xo xoa xp
xr xra xs xv xx xxc xxk xxr xxu ye ykc ys yu za""".split())
LANGUAGE = set("""
aar abk ace ach ada ady afa afh afr ain aka akk alb ale alg alt amh ang anp apa ara arc arg arm arn arp art arw asm ast ath aus ava ave awa aym aze
bad bai bak bal bam ban baq bas bat bej bel bem ben ber bho bih bik bin bis bla bnt bos bra bre btk bua bug bul bur byn cad cai car cat cau ceb cel
cha chb che chg chi chk chm chn cho chp chr chu chv chy cmc cnr cop cor cos cpe cpf cpp cre crh crp csb cus cze dak dan dar day del den dgr din div
doi dra dsb dua dum dut dyu dzo efi egy eka elx eng enm epo est ewe ewo fan fao fat fij fil fin fiu fon fre frm fro frr frs fry ful fur gaa gay gba
gem geo ger gez gil gla gle glg glv gmh goh gon gor got grb grc gre grn gsw guj gwi hai hat hau haw heb her hil him hin hit hmn hmo hrv hsb hun hup
iba ibo ice ido iii ijo iku ile ilo ina inc ind ine inh ipk ira iro ita jav jbo jpn jpr jrb kaa kab kac kal kam kan kar kas kau kaw kaz kbd kha khi
khm kho kik kin kir kmb kok kom kon kor kos kpe krc krl kro kru kua kum kur kut lad lah lam lao lat lav lez lim lin lit lol loz ltz lua lub lug lui
lun luo lus mac mad mag mah mai mak mal man mao map mar mas may mdf mdr men mga mic min mis mkh mlg mlt mnc mni mno moh mon mos mul mun mus mwl mwr
myn myv nah nai nap nau nav nbl nde ndo nds nep new nia nic niu nno nob nog non nor nqo nso nub nwc nya nym nyn nyo nzi oci oji ori orm osa oss ota
oto paa pag pal pam pan pap pau peo per phi phn pli pol pon por pra pro pus que raj rap rar roa roh rom rum run rup rus sad sag sah sai sal sam san
sas sat scn sco sel sem sga sgn shn sid sin sio sit sla slo slv sma sme smi smj smn smo sms sna snd snk sog som son sot spa srd srn srp srr ssa ssw
suk sun sus sux swa swe syc syr tah tai tam tat tel tem ter tet tgk tgl tha tib tig tir tiv tkl tlh tli tmh tog ton tpi tsi tsn tso tuk tum tup tur
tut tvl twi tyv udm uga uig ukr umb und urd uzb vai ven vie vol vot wak wal war was wel wen wln wol xal xho yao yap yid yor ypk zap zbl zen zha znd
zul zun zxx zza""".split())
RELATOR = {x.strip()[4:]: x.strip()[:3] for x in " ".join("""
abr abridger | acp art copyist | act actor | adi art director | adp adapter | afd assistant film director | anc announcer | anl analyst | anm animator | ann annotator |
ant bibliographic antecedent | ape appellee | apl appellant | app applicant | aqt author in quotations or text abstracts | arc architect | ard artistic director | arr
arranger | art artist | asg assignee | asn associated name | ato autographer | att attributed name | auc auctioneer | aud author of dialog | aue audio engineer | aup
audio producer | aus screenwriter | aut author | bdd binding designer | bjd bookjacket designer | bka book artist | bkd book designer | bkp book producer | blw blurb
writer | bnd binder | bpd bookplate designer | brd broadcaster | brl braille embosser | bsl bookseller | cad casting director | cas caster | ccp conceptor | chr
choreographer | cli client | cll calligrapher | clr colorist | clt collotyper | cmm commentator | cmp composer | cmt compositor | cnd conductor | cng cinematographer |
cns censor | coe contestant-appellee | col collector | com compiler | con conservator | cop camera operator | cor collection registrar | cos contestant | cot
contestant-appellant | cou court governed | cov cover designer | cpc copyright claimant | cpe complainant-appellee | cph copyright holder | cpl complainant | cpt
complainant-appellant | cre creator | crp correspondent | crr corrector | crt court reporter | csl consultant | csp consultant to a project | cst costume designer | ctb
contributor | cte contestee-appellee | ctg cartographer | ctr contractor | cts contestee | ctt contestee-appellant | cur curator | cwt commentator for written text | dbd
dubbing director | dbp distribution place | dfd defendant | dfe defendant-appellee | dft defendant-appellant | dgc degree committee member | dgg degree granting
institution | dgs degree supervisor | dis dissertant | djo dj | dln delineator | dnc dancer | dnr donor | dpc depicted | dpt depositor | drm draftsman | drt director |
dsr designer | dst distributor | dtc data contributor | dte dedicatee | dtm data manager | dto dedicator | dub dubious author | edc editor of compilation | edd editorial
director | edm editor of moving image work | edt editor | egr engraver | elg electrician | elt electrotyper | eng engineer | enj enacting jurisdiction | etr etcher | evp
event place | exp expert | fac facsimilist | fds film distributor | fld field director | flm film editor | fmd film director | fmk filmmaker | fmo former owner | fmp film
producer | fnd funder | fon founder | fpy first party | frg forger | gdv game developer | gis geographic information specialist | gst guest | his host institution | hnr
honoree | hst host | ill illustrator | ilu illuminator | ink inker | ins inscriber | inv inventor | isb issuing body | itr instrumentalist | ive interviewee | ivr
interviewer | jud judge | jug jurisdiction governed | lbr laboratory | lbt librettist | ldr laboratory director | led lead | lee libelee-appellee | lel libelee | len
lender | let libelee-appellant | lgd lighting designer | lie libelant-appellee | lil libelant | lit libelant-appellant | lsa landscape architect | lse licensee | lso
licensor | ltg lithographer | ltr letterer | lyr lyricist | mcp music copyist | mdc metadata contact | med medium | mfp manufacture place | mfr manufacturer | mka makeup
artist | mod moderator | mon monitor | mrb marbler | mrk markup editor | msd musical director | mte metal engraver | mtk minute taker | mup music programmer | mus
musician | mxe mixing engineer | nan news anchor | nrt narrator | onp onscreen participant | opn opponent | org originator | orm organizer | osp onscreen presenter | oth
other | own owner | pad place of address | pan panelist | pat patron | pbd publishing director | pbl publisher | pdr project director | pfr proofreader | pht photographer
| plt platemaker | pma permitting agency | pmn production manager | pnc penciller | pop printer of plates | ppm papermaker | ppt puppeteer | pra praeses | prc process
contact | prd production personnel | pre presenter | prf performer | prg programmer | prm printmaker | prn production company | pro producer | prp production place | prs
production designer | prt printer | prv provider | pta patent applicant | pte plaintiff-appellee | ptf plaintiff | pth patent holder | ptt plaintiff-appellant | pup
publication place | rap rapporteur | rbr rubricator | rcd recordist | rce recording engineer | rcp addressee | rdd radio director | red redaktor | ren renderer | res
researcher | rev reviewer | rpc radio producer | rps repository | rpt reporter | rpy responsible party | rse respondent-appellee | rsg restager | rsp respondent | rsr
restorationist | rst respondent-appellant | rth research team head | rtm research team member | rxa remix artist | sad scientific advisor | sce scenarist | scl sculptor |
scr scribe | sde sound engineer | sds sound designer | sec secretary | sfx special effects provider | sgd stage director | sgn signer | sht supporting host | sll seller |
sng singer | spk speaker | spn sponsor | spy second party | srv surveyor | std set designer | stg setting | stl storyteller | stm stage manager | stn standards body | str
stereotyper | swd software developer | tad technical advisor | tau television writer | tcd technical director | tch teacher | ths thesis advisor | tld television director
| tlg television guest | tlh television host | tlp television producer | trc transcriber | trl translator | tyd type designer | tyg typographer | uvp university place |
vac voice actor | vdg videographer | vfx visual effects provider | wac writer of added commentary | wal writer of added lyrics | wam writer of accompanying material | wap
writer of approbation | wat writer of added text | waw writer of afterword | wdc woodcutter | wde wood engraver | wfs writer of film story | wft writer of intertitles |
wfw writer of foreword | win writer of introduction | wit witness | wpr writer of preface | wst writer of supplementary textual content | wts writer of television story
""".split()).split(" | ")}
CLASS_SCHEME = set("""
accs acmccs adc agift agricola agrissc anscr ardocs asb azdocs bar bcl bcmc bisacsh bizga bkl bliss blissc blsrissc bsbddc bwlb cacodoc cadocs ccolon
ccpgq ccd cddir celex chfbn cidades cjurrom clc clutscny cmedlit codocs cscjb cslj cstud cutterec ddc dfg dhb-jdgklass dk5s dopaed egedeklass ekl farl
farma fcps fiaf fid finagri fivr fivs flarch fldocs fna fnb frtav gadocs gccn gfdc geothes gestsk ghbs iadocs ics iconclass ifzs inspec ipc isced
ivdcc jelc jstormcs kab kfmod kktb knt ksdocs kssb kuvacs laclaw ladocs lcc lndn loovs methepp mf-klass midocs misklass mmlcc modocs moys mpilcs mpkkl
msc msdocs mtlc mu naics nasasscg nbdocs ncdocs ncsbl ncsclt nhcp nicem niv njb nlm nmdocs no-ujur-cmr no-ujur-cnip no-ureal-ca no-ureal-cb
no-ureal-cg noterlyd nvdocs nwbib nydocs ohdocs okdocs oosk ordocs padocs pcesm pcev pcjv pim pssppbkj rdi rich ridocs rilm roy rpb rswk rubbk rubbkd
rubbkk rubbkm rubbkmv rubbkn rubbknp rubbko rubbks rueskl rugasnti rvk sbb scdocs scia sddocs sdnb sfb siblcs siso skb smm srnlc ssd ssgn sswd stub
suaslc sudocs swank taikclas taykl teatkl thema txdocs tykoma ubtkl/2 udc uef undocs upsylon usgslcs utdocs utk utklklass utklklassex veera vsiso
wadocs whulcs widocs wydocs ykl z zdbs
""".split())
