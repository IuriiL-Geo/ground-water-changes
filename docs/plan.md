# План дослідження: зміни гравітаційного поля Землі (GRACE/GRACE-FO) і рівень підземних вод

Dec 16, 2026 · @Yur

## 1. Мета, завдання та гіпотези

Мета — кількісно пов'язати місячні зміни гравітаційного поля Землі за даними GRACE (2002–2017) і GRACE-FO (з 2018 р.) зі змінами запасів і рівнів підземних вод на території України та визначити, на яких просторових масштабах супутникова гравіметрія відтворює свердловинні спостереження.

Дослідження спирається лише на відкриті дані. Усі набори завантажують безкоштовно; для частини з них (NASA Earthdata, Copernicus CDS) потрібна безкоштовна реєстрація.

**Завдання**

1. Сформувати однорідний ряд аномалій загальних запасів води (TWSA) за 2002–2026 рр. із коефіцієнтів Стокса Level-2 RL06.3 і масконних рішень.
2. Виділити складову підземних вод (GWSA), віднявши ґрунтову вологу, сніг і воду рослинного покриву за моделями GLDAS і ERA5-Land, а також поверхневі води водосховищ за супутниковою альтиметрією DAHITI.
3. Перевірити TWSA вертикальними зміщеннями ГНСС-станцій, а GWSA — рядами рівнів із відкритих баз свердловин (EUGM, GROW, GGMN), передусім у транскордонних басейнах.
4. Оцінити тренди, сезонні амплітуди, посухи та окремі події, зокрема спрацювання Каховського водосховища в червні 2023 р.
5. Створити відкрите програмне забезпечення (обчислювальне ядро на Java) і набір картографічних сценаріїв GMT.
6. Підготувати 2–3 публікації та доповідь на конференції.

**Наукова новизна**

- Оцінка охоплює всю територію України і басейн Дніпра. Наявні дослідження за GRACE для регіону зосереджені на транскордонному басейні Західного Бугу площею ≈40 тис. км² ([Solovey et al., 2025](https://gq.pgi.gov.pl/article/view/34405); [Śliwińska-Bronowicz et al., 2025](https://www-app2.gfz.de/grace-references/b2hd-2025ScTEn100981023S.html)).
- Фізико-геодезичне опрацювання (числа Лява навантаження k′ₙ і h′ₙ, низькі степені з лазерної локації, еліпсоїдальні ефекти) поєднано з двома незалежними перевірками на відкритих даних: вертикальними зміщеннями ГНСС-станцій і свердловинними рядами.
- Відгук підземних вод півдня України на спрацювання Каховського водосховища оцінюють як різницю між дефіцитом мас за GRACE-FO і втратою поверхневої води за альтиметрією та оптичними знімками. Саму втрату води (≈20,4 км³ за 30 діб) уже відтворено за гравіметричними орбітальними даними ([Yi et al., 2025](https://www-app2.gfz.de/grace-references/b2hd-2025WRR....6138314Y.html)), але реакцію підземних вод у наступні роки не вивчено.
- Усі вхідні дані відкриті, тому будь-хто може повністю відтворити результати за кодом і сценаріями з репозиторію.

**Гіпотези**

- Г1. Сезонні вертикальні зміщення ГНСС-станцій України після вилучення атмосферного й океанічного навантаження узгоджуються за амплітудою і фазою з прогнозом, обчисленим за коефіцієнтами GRACE.
- Г2. У транскордонних басейнах, де є відкриті свердловинні ряди сусідніх країн, GWSA за GRACE корелює з ними з коефіцієнтом r ≥ 0,6 (цільовий критерій).
- Г3. Від'ємний тренд загальних запасів води, оцінений для басейну Західного Бугу як −8,8 ± 5,2 мм/рік за 2012–2023 рр. ([Solovey et al.](https://par.nsf.gov/biblio/10577738)), охоплює центральні та південні області і значною мірою зумовлений підземними водами.
- Г4. Після червня 2023 р. дефіцит мас у нижній течії Дніпра за GRACE-FO перевищує втрату поверхневої води, а надлишок відповідає спрацюванню підземних вод.

## 2. Теоретичні засади

Місячні відхилення коефіцієнтів Стокса від середнього поля переводять у поверхневу густину мас і подають як еквівалентну водну товщу (EWH, мм). Масу вважають зосередженою в тонкому шарі на поверхні Землі, а пружну деформацію Землі під навантаженням враховують числами Лява навантаження k′ₙ (Wahr et al., 1998; Farrell, 1972):

```latex
\Delta h_w(\theta,\lambda)=\frac{a\,\rho_e}{3\,\rho_w}\sum_{n=1}^{N}\sum_{m=0}^{n}\frac{2n+1}{1+k'_n}\,\tilde W_n\,\bar P_{nm}(\cos\theta)\left[\Delta\bar C_{nm}\cos m\lambda+\Delta\bar S_{nm}\sin m\lambda\right]
```

Тут a = 6 378 136,3 м — велика піввісь, ρₑ ≈ 5517 кг/м³ — середня густина Землі, ρ\_w = 1000 кг/м³ — густина води, P̄ₙₘ — повністю нормовані приєднані функції Лежандра, θ — коширота, ΔC̄ₙₘ і ΔS̄ₙₘ — відхилення від середнього за опорний період (наприклад, 2004,0–2009,999), W̃ₙ — ваги згладжувального фільтра.

Ваги фільтра Гауса з радіусом r (Jekeli, 1981) обчислюють рекурентно. Для великих n і малих r рекурсія нестійка, тому ряд обрізають, щойно ваги стають меншими за 10⁻¹⁰:

```latex
b=\frac{\ln 2}{1-\cos(r/a)},\qquad \tilde W_0=1,\qquad \tilde W_1=\frac{1+e^{-2b}}{1-e^{-2b}}-\frac{1}{b},\qquad \tilde W_{n+1}=-\frac{2n+1}{b}\,\tilde W_n+\tilde W_{n-1}
```

Запаси підземних вод отримують із рівняння водного балансу, віднімаючи від загальних запасів модельні складові: ґрунтову вологу (SM), сніговий водний еквівалент (SWE), поверхневі води (SWS) і воду рослинного покриву (CWS):

```latex
\Delta GWS=\Delta TWS-\Delta SM-\Delta SWE-\Delta SWS-\Delta CWS
```

Для порівняння зі свердловинами зміну запасів переводять у зміну рівня безнапірного горизонту через коефіцієнт водовіддачі S\_y:

```latex
\Delta H_{gw}=\frac{\Delta GWS}{S_y}
```

Значення S\_y беруть лише з відкритих джерел: атрибутів баз свердловин, пористості з глобальних гідрогеологічних карт GLHYMPS 2.0 (Huscroft et al., 2018) і фахової літератури. Тому основне порівняння зі свердловинами ведуть за стандартизованими аномаліями (z-оцінками), а S\_y задають діапазоном і враховують у бюджеті похибок.

Друга незалежна перевірка — вертикальні зміщення ГНСС-станцій від пружного навантаження. Їх прогнозують із тих самих коефіцієнтів через числа Лява навантаження h′ₙ (Davis et al., 2004; van Dam et al., 2007):

```latex
\Delta r(\theta,\lambda)=a\sum_{n=1}^{N}\sum_{m=0}^{n}\frac{h'_n}{1+k'_n}\,\tilde W_n\,\bar P_{nm}(\cos\theta)\left[\Delta\bar C_{nm}\cos m\lambda+\Delta\bar S_{nm}\sin m\lambda\right]
```

Для цього порівняння степінь 1 перераховують у систему центра фігури Землі, а з рядів ГНСС вилучають неприпливне атмосферне й океанічне навантаження.

**Обов'язкові поправки перед синтезом**

- Заміна C₂₀ і C₃₀ значеннями з лазерної локації супутників (технічна примітка TN-14); її оновлюють разом із кожним релізом Level-2.
- Додавання коефіцієнтів 1-го степеня, тобто руху геоцентра (технічна примітка TN-13, метод Sun et al., 2016).
- Вилучення тренду гляціоізостатичного врівноваження (GIA) за моделлю ICE-6G\_D (Peltier et al., 2018). Для України поправку слід оцінити кількісно, а не відкидати апріорі.
- Декореляція смугастих похибок (Swenson & Wahr, 2006) або фільтр DDK (Kusche et al., 2009).
- Відновлення сигналу, втраченого через згладжування та «витікання» між сусідніми областями, коефіцієнтами підсилення (Landerer & Swenson, 2012).

**Просторова роздільність.** Ефективна роздільність GRACE становить близько 300 км. За оцінкою Vishwakarma et al. (2018), басейн площею ≈63 тис. км² можна відтворити з похибкою ≈2 см EWH, і результат залежить від методу корекції. Тому свердловинні дані порівнюють із GRACE на рівні басейнів і регіонів, а не окремих пікселів.

## 3. Район дослідження і дані

Основний район — уся Україна з розбиттям на великі річкові басейни; басейн Західного Бугу слугує полігоном для перевірки методики, бо для нього вже є опубліковані оцінки за GRACE. Площі наведено орієнтовно; їх уточнять за межами басейнів HydroBASINS.

| Район | Площа, тис. км² | Роль у дослідженні |
| --- | --- | --- |
| Україна загалом | ≈603,6 | основний регіональний ряд TWSA і GWSA |
| Басейн Дніпра (українська частина) | ≈290 | головний басейн для аналізу GWSA і порівняння з ГНСС |
| Дністер і Південний Буг разом | ≈136 | південно-західний регіон |
| Сіверський Донець | ≈99 | східний регіон; відкритих наземних даних найменше |
| Західний Буг (транскордонний) | ≈40 | перевірка методики: опубліковані результати і відкриті свердловини польської частини |
| Тиса (транскордонний) | ≈157 | перевірка GWSA за відкритими свердловинами Угорщини й Румунії |
| Колишнє Каховське водосховище з прилеглими територіями | — | аналіз події червня 2023 р. |

**Набори даних**

| Набір даних | Що дає | Період, роздільність | Формат | Де взяти |
| --- | --- | --- | --- | --- |
| [GRACE/GRACE-FO Level-2 RL06.3](https://podaac.jpl.nasa.gov/dataset/GRACEFO_L2_CSR_MONTHLY_0063) (CSR, JPL, GFZ) | місячні коефіцієнти Стокса до степеня 60; GFZ — також до 96 | з 2002 р., щомісяця | ASCII | PO.DAAC, ISDC GFZ |
| [TN-13, TN-14](https://podaac.jpl.nasa.gov/gravity/gracefo-documentation) | степінь 1; C₂₀ і C₃₀ із лазерної локації | оновлюються з кожним релізом | ASCII | PO.DAAC |
| [Маскони JPL RL06.3Mv04](https://podaac.jpl.nasa.gov/dataset/TELLUS_GRAC-GRFO_MASCON_GRID_RL06.3_V4) (також варіант CRI) | EWH на сітці 0,5° з коефіцієнтами підсилення | з квітня 2002 р. | netCDF-4 | PO.DAAC |
| [Маскони CSR RL06.3](https://www2.csr.utexas.edu/grace/RL06_mascons.html) | EWH на сітці 0,25°, подання на еліпсоїді | з 2002 р. | netCDF | CSR, Техаський університет |
| ICE-6G\_D | тренд GIA у коефіцієнтах | статична модель | ASCII | автори моделі |
| GLDAS-2.1 (Noah, CLSM, VIC) | ґрунтова волога, сніг, вода рослинного покриву | з 2000 р.; 0,25° або 1°, щомісяця | netCDF | NASA GES DISC |
| GLDAS-2.2 CLSM з асиміляцією GRACE | модельні запаси підземних вод для порівняння | з 2003 р.; 0,25°, щодоби | netCDF | NASA GES DISC |
| ERA5-Land | альтернативна ґрунтова волога і сніг; опади, випаровування, стік | з 1950 р.; 0,1° | netCDF, GRIB | Copernicus CDS |
| G3P | глобальний продукт підземних вод за гравіметрією для порівняння | період GRACE і GRACE-FO | netCDF | [DOI 10.5880/G3P.2023.001](https://doi.org/10.5880/G3P.2023.001) |
| [EUGM](https://essd.copernicus.org/preprints/essd-2026-748/essd-2026-748.pdf) | рівні підземних вод: 15 760 пунктів у 24 країнах Європи, серед них Польща, Угорщина, Румунія | щомісяця; ряди завершуються не раніше 2000 р. | таблиці, CC BY 4.0 | [Zenodo](https://doi.org/10.5281/zenodo.21891416) |
| [GROW](https://openscience.ub.uni-mainz.de/handle/20.500.12030/15987) | понад 200 тис. рядів рівнів і глибин підземних вод із 55 країн з атрибутами | щодоби, щомісяця або щороку | таблиці | Scientific Data |
| GGMN | рівні підземних вод від національних служб | залежить від країни | завантаження з порталу | [IGRAC GGIS](https://ggis.un-igrac.org/view/tba/) |
| ГНСС, Nevada Geodetic Laboratory | щодобові координати станцій України й сусідніх країн (обробка GipsyX) | залежить від станції; щодоби | текстові ряди | NGL |
| [Зміщення ГНСС для гідрогеодезії](https://essd.copernicus.org/articles/18/9057/2026/) (Klos et al., 2026) | відібрані вертикальні зміщення 4443 антен у Європі й сусідніх регіонах | 1994–2023, щодоби | текстові ряди | [DOI 10.18150/68WQXO](https://doi.org/10.18150/68WQXO) |
| [DAHITI](https://dahiti.dgfi.tum.de) | рівні, площі й зміни об'єму водойм і річок за альтиметрією та оптичними знімками | для окремих точок на Дніпрі — [з 2008 р.](https://dahiti.dgfi.tum.de/1993) | текстові ряди | DGFI-TUM |
| Sentinel-2, Landsat | площа водного дзеркала колишнього Каховського водосховища | 10–30 м | GeoTIFF | Copernicus, USGS |
| [GLHYMPS 2.0](https://dx.doi.org/10.5683/sp2/dlgxyo) | пористість і проникність для оцінки діапазону S\_y | статична карта | векторні полігони | Scholars Portal Dataverse |
| HydroBASINS | межі басейнів | статичні | shapefile | HydroSHEDS |

**Відкриті наземні дані для України.** Скільки українських свердловин є у відкритих базах, заздалегідь невідомо. У базі EUGM серед постачальників даних названо Інститут геологічних наук НАН України, але з опису не видно, чи увійшли українські ряди до остаточного набору. Ряди державного моніторингу ([587 пунктів підземних вод у 2026 р.](https://www.me.gov.ua/News/Print/7da0572e-8c2a-47db-99ac-0cc9465b7de8?lang=uk-UA)) у відкритому машинозчитуваному вигляді не знайдено, тому в плані їх не використовують; якщо їх оприлюднять, наприклад на data.gov.ua, їх додадуть.

Перший етап — інвентаризація EUGM, GROW і GGMN для України та прикордонних басейнів, а також список ГНСС-станцій з рядами від 5 років. Якщо українських свердловинних рядів мало, головними незалежними перевірками стають ГНСС-станції на території України і свердловини сусідніх країн у транскордонних басейнах.

## 4. Методика обробки

Обробка має два незалежні шляхи до TWSA — власний сферично-гармонічний синтез і готові маскони; їх збіг є головною перевіркою власного коду, а ГНСС-станції та відкриті свердловинні ряди — незалежними перевірками TWSA і GWSA.

*Diagram: Власна TWSA звіряється з масконами і ГНСС, а GWSA — зі свердловинами (схема обробки · 3 джерела даних, 2 перевірки)*

Виділено головне порівняння дослідження; маскони потрібні лише для контролю власного синтезу і не входять у підсумкову GWSA.

1. **Підготовка даних.** Завантаження файлів GSM трьох центрів, TN-13, TN-14, масконів, GLDAS, ERA5-Land, рядів DAHITI, відкритих баз свердловин і координат ГНСС-станцій; перевірка повноти місяців; єдина часова вісь (середина інтервалу осереднення, десяткові роки).
2. **Власний синтез TWSA.** Віднімання середнього поля за опорний період; заміна C₂₀ і C₃₀, додавання степеня 1; вилучення тренду GIA; декореляція; фільтр Гауса з радіусом 300 км (для порівняння — DDK); синтез EWH на сітці 0,5° за формулою з розділу 2.
3. **Відновлення сигналу.** До модельних TWS (GLDAS) застосовують той самий фільтр і знаходять коефіцієнт підсилення k, що мінімізує ‖TWS − k·TWS\_ф‖²; для басейнів — окремий k, для сітки — поклітинні значення.
4. **Виділення GWSA.** Від TWSA віднімають SM, SWE і CWS з ансамблю моделей, а також SWS водосховищ Дніпровського каскаду, оцінену за рівнями й площами DAHITI та оптичними знімками. Кожну модель приводять до того самого опорного періоду, а для гармонічного шляху — до того самого згладжування.
5. **Свердловини з відкритих баз.** Відбір рядів EUGM, GROW і GGMN для України та транскордонних басейнів; контроль якості (викиди, розриви, зміни відліку); місячні середні та аномалії відносно того самого опорного періоду; z-оцінки; осереднення по басейну (полігони Вороного або крігінг); перерахунок у запаси — з S\_y у вигляді діапазону.
6. **ГНСС.** Щодобові вертикальні координати NGL для станцій України й сусідніх країн; вилучення атмосферного й океанічного навантаження та стрибків через заміну антен; місячні середні; порівняння з прогнозом за формулою зміщень із розділу 2.
7. **Аналіз рядів.** Модель: зсув, лінійний тренд, річна і піврічна гармоніки та залишок; параметри — методом найменших квадратів з урахуванням автокореляції залишків. Далі — кореляція і часове запізнення між GWSA та свердловинами, індекси посухи; для події 2023 р. — порівняння дефіциту мас за GRACE-FO із втратою поверхневої води та з контрольними регіонами.
8. **Пониження масштабу (за потреби).** Перехід до сітки 0,1° методом випадкового лісу з предикторами: опади, випаровування, стік, ґрунтова волога — як у дослідженнях басейну Західного Бугу.

Модель часового ряду для кожної клітинки або басейну (T = 1 рік):

```latex
x(t)=x_0+v\,(t-t_0)+\sum_{k=1}^{2}\left[A_k\cos\frac{2\pi k\,(t-t_0)}{T}+B_k\sin\frac{2\pi k\,(t-t_0)}{T}\right]+\varepsilon(t)
```

## 5. Перевірка, точність і невизначеності

Кожен результат перевіряють двічі: незалежною реалізацією того самого обчислення і незалежними спостереженнями. Критерії нижче — цільові значення проєкту, їх уточнюють після першого року даних.

| Перевірка | Еталон | Цільовий критерій |
| --- | --- | --- |
| Синтез і фільтр власного коду | gravity-toolkit (Python) на тих самих вхідних файлах | розбіжність < 0,01 мм EWH |
| Регіональна TWSA | маскони JPL і CSR RL06.3 | r > 0,9 для середнього по Україні |
| Вертикальні зміщення станцій | ряди ГНСС (NGL) після вилучення атмосферного й океанічного навантаження | узгодженість річної амплітуди й фази; для мережі GeoTerrace поправка за гідрологічне навантаження зменшила річну амплітуду на 33 з 34 станцій, медіана — 56,1 % ([Forostyna et al., 2026](https://www.earthdoc.org/content/papers/10.3997/2214-4609.202659084)) |
| Замкненість водного балансу | P − ET − R за ERA5-Land | узгодженість зі зміною TWSA; для Західного Бугу отримано R² = 0,77 ([Solovey et al., 2025](https://gq.pgi.gov.pl/article/view/34405)) |
| GWSA і свердловини | z-оцінки рівнів у відкритих базах (EUGM, GROW, GGMN) | r ≥ 0,6 і оцінене запізнення |
| GWSA і готові продукти | G3P і GLDAS-2.2 CLSM | узгодженість трендів і сезонності; розбіжності пояснено |
| Чутливість до вибору | 3 центри × 2 фільтри × 3 моделі ґрунтової вологи | розкид ансамблю як оцінка систематичної похибки |

**Бюджет похибок.** Сумарна невизначеність GWSA складається з похибок коефіцієнтів GRACE (каліброваних σ і залишкового витікання), розкиду моделей ґрунтової вологи та снігу і невизначеності S\_y для переходу до рівнів. Похибку тренду оцінюють з урахуванням автокореляції залишків (модель AR(1), ефективна кількість ступенів вільності).

**Пропуски в даних.** Між місіями GRACE і GRACE-FO є розрив близько 11 місяців (2017–2018), а в обох місіях бракує окремих місяців. Тренд і гармоніки оцінюють лише за наявними місяцями; для безперервних рядів (індекси посухи) пропуски заповнюють реконструкцією і позначають на рисунках.

## 6. Програмне забезпечення: Java і GMT

Java підходить для обчислювального ядра проєкту. Сферично-гармонічний синтез, фільтри, метод найменших квадратів і статистика — це цикли та лінійна алгебра, які JVM виконує швидко, а сувора типізація і модульні тести полегшують контроль коду, який пише Claude Code. Слабкі місця — менше готових геодезичних бібліотек, ніж у Python, обмежений запис netCDF-4 і відсутність офіційного Java-інтерфейсу до GMT.

| Задача | Java (рекомендовано) | Python (для порівняння) |
| --- | --- | --- |
| Читання netCDF і HDF5 | [NetCDF-Java](https://www.unidata.ucar.edu/taxonomy/term/4) 5.11 (жовтень 2026) читає netCDF-4; сама бібліотека [пише лише netCDF-3](https://github.com/unidata/netcdf-java), netCDF-4 — через JNI до netCDF-C | xarray, netCDF4 |
| Файли GSM Level-2 | власний парсер рядків GRCOF2 (≈100 рядків) | gravity-toolkit |
| Функції Лежандра, синтез, аналіз | власна реалізація зі стандартними рекурсіями для повного нормування | pyshtools, gravity-toolkit |
| Статичні моделі поля (ICGEM та ін.) | [Orekit](https://www.orekit.org/static/changes.html) 13.1 — читачі форматів ICGEM, SHM, EGM | pyshtools |
| Лінійна алгебра, статистика | Hipparchus, EJML | numpy, scipy, statsmodels |
| Машинне навчання для пониження масштабу | Smile або Tribuo | scikit-learn, XGBoost |
| Рисунки GMT | виклик `gmt` через ProcessBuilder або окремі shell-сценарії | [PyGMT](https://forum.generic-mapping-tools.org/c/news/8) 0.19 (липень 2026) |
| Збирання і тести | Maven, JUnit 5 | pip або conda, pytest |

**Рекомендований стек**

- JDK 21 LTS (перехід на JDK 25 LTS — після перевірки сумісності бібліотек), Maven (pom.xml, Maven Wrapper для фіксації версії), JUnit 5.
- NetCDF-Java для читання масконів і моделей; результати-сітки записувати у netCDF-3 (формат COARDS/CF), який GMT читає напряму.
- Hipparchus для лінійної алгебри, МНК і статистики; Orekit — лише якщо знадобляться статичні моделі поля.
- [GMT 6.7.0](https://docs.generic-mapping-tools.org/6.7/changes.html) (випущено 30 липня 2026 р.) і Ghostscript для рисунків.
- Невелике окреме середовище Python з gravity-toolkit — тільки для перехресної перевірки, не для основних обчислень.

**Зв'язка Java → GMT.** Java записує сітки (netCDF-3) і часові ряди (текстові таблиці) у `data/processed`, а рисунки будують окремі сценарії GMT. Так рисунок можна переробити без повторних обчислень. Приклад сценарію карти тренду:

```bash
#!/usr/bin/env bash
# Рис. 1. Тренд GWSA за 2002–2026 рр., мм/рік
gmt begin fig01_gwsa_trend png,pdf
  gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 9p,Helvetica
  gmt makecpt -Cpolar -T-15/15/1 -D
  gmt grdimage data/processed/gwsa_trend.nc -R22/41/44/53 -JM16c -Q
  gmt coast -EUA+p1p,black -N1/0.5p,gray40 -W0.25p -Baf
  gmt colorbar -DJBC+w10c/0.4c+o0/1c -Bxaf+l"Тренд GWSA, мм/рік"
gmt end
```

**Українські підписи в GMT.** Стандартні шрифти GMT працюють з 8-бітними кодуваннями, тому для кирилиці задають PS\_CHAR\_ENCODING = ISO-8859-5, а текст підписів зберігають у цьому кодуванні (наприклад, перетворюють утилітою iconv). У ISO-8859-5 є літери і, ї, є, але немає «ґ». Це треба перевірити на першому тестовому рисунку і за потреби підключити власний шрифт.

## 7. Організація розробки з Claude Code

Claude Code працює найкраще, коли проєкт має чітку структуру, файл правил CLAUDE.md і тести, якими модель сама перевіряє написаний код.

```text
grace-groundwater/
├── CLAUDE.md               правила проєкту для Claude Code
├── pom.xml
├── src/main/java/ua/geodesy/gracegw/
│   ├── io/       читання GSM, TN-13/14, netCDF; запис сіток
│   ├── sh/       функції Лежандра, синтез, аналіз
│   ├── filter/   фільтр Гауса, декореляція, DDK
│   ├── corr/     степінь 1, C20/C30, GIA, витікання
│   ├── hydro/    віднімання моделей, свердловини, Sy
│   ├── stats/    тренди, гармоніки, кореляції, ансамблі
│   └── app/      командний рядок і конфігурація
├── src/test/java/          модульні та аналітичні тести
├── config/                 параметри запусків
├── scripts/gmt/            сценарії рисунків
├── scripts/check/          перехресна перевірка (gravity-toolkit)
├── data/raw/               вихідні дані, поза git
├── data/processed/         результати, поза git
└── docs/                   методика, журнал рішень
```

**Що записати в CLAUDE.md**

- Константи та конвенції: a, GM, ρₑ, ρ\_w; повне нормування сферичних функцій; коширота в формулах; одиниці — мм EWH; опорний період.
- Правило: біля кожної формули в коді — коментар із джерелом і номером рівняння.
- Команди збирання, тестів (`./mvnw test`) і побудови рисунків.
- Заборона змінювати `data/raw`; облікові дані NASA Earthdata — лише в `~/.netrc`, не в репозиторії.
- Правила рисунків: GMT, кодування підписів, шрифти, розміри за вимогами журналу.
- Мова коментарів і повідомлень комітів.

**Цикл розробки одного модуля**

1. У режимі планування описати модуль і погодити інтерфейси, перш ніж Claude Code почне писати код.
2. Спершу — аналітичні тести: синтез одного коефіцієнта з відомим розподілом, тотожність Парсеваля, навантаження сферичною шапкою з відомим розв'язком, аналіз після синтезу повертає вихідні коефіцієнти.
3. Реалізація → `./mvnw test` → порівняння з еталоном у `scripts/check`.
4. Невеликі коміти з поясненням; суттєві рішення (фільтр, опорний період, вибір моделей) — у `docs/decisions.md`.
5. Рисунки: Claude Code запускає сценарій GMT, відкриває отриманий PNG і виправляє підписи, шкали та накладання.
6. Великі файли даних не відкривати цілком: давати Claude Code заголовки (`ncdump -h`) і невеликі вибірки.

## 8. Календарний план

*Chart: Головна віха — перевірка власного синтезу до кінця червня 2027 р. (календарний план · 7 етапів, 4 віхи)*

Етапи частково перекриваються. Інвентаризацію відкритих свердловинних рядів і ГНСС-станцій виконують у перший місяць, бо від неї залежить етап «GWSA і свердловини»; пониження масштабу виконують лише за потреби. Дати — пропозиція, їх змінюють у рядках даних діаграми.

## 9. Очікувані результати, публікації та ризики

Головний результат — перевірений ряд GWSA для України за 2002–2026 рр. з оцінкою точності та відкритий код, який його відтворює.

**Результати**

- Карти трендів і сезонних амплітуд TWSA і GWSA (GMT) та часові ряди для басейнів із розділу 3.
- Залежність узгодженості GRACE із свердловинами від площі басейну.
- Оцінка відгуку підземних вод на спрацювання Каховського водосховища.
- Репозиторій із кодом, тестами і сценаріями GMT, архівований із DOI (наприклад, Zenodo).

**Публікації**

1. Методична стаття про власний синтез, поправки та перевірку — фаховий журнал України (наприклад, «Геодинаміка» або «Геодезія, картографія і аерофотознімання»).
2. Стаття для журналу Scopus про запаси підземних вод України за GRACE і GRACE-FO.
3. Доповідь на GeoTerrace-2027 (Львів, орієнтовно жовтень 2027 р.).

**Ризики**

| Ризик | Наслідок | Як зменшити |
| --- | --- | --- |
| Мало українських рядів у відкритих базах свердловин | слабша перевірка GWSA на території України | перевірка за ГНСС; свердловини сусідніх країн у транскордонних басейнах; порівняння з G3P і GLDAS-2.2 |
| Немає відкритих значень S\_y для більшості пунктів | невизначеність переходу від рівнів до запасів | порівняння за z-оцінками; S\_y як діапазон за GLHYMPS 2.0 і літературою |
| Нерівномірне покриття ГНСС-станціями, стрибки через заміну обладнання | прогалини в перевірці TWSA | станції з рядами від 5 років; моделювання стрибків; осереднення по регіонах |
| Роздільність GRACE близько 300 км | невизначеність для малих басейнів | агрегування до басейнів від ≈60 тис. км², маскони, пониження масштабу |
| Похибки моделей ґрунтової вологи | зміщення GWSA | ансамбль GLDAS і ERA5-Land, розкид як похибка |
| Розрив 2017–2018 і пропущені місяці | неповні ряди | оцінка тренду без інтерполяції; реконструкція лише для індексів |
| Менше готових бібліотек для Java | довша розробка, ризик помилок | аналітичні тести, перевірка проти gravity-toolkit |
| Кирилиця в GMT | неправильні символи на рисунках | тест кодування на першому рисунку |
| Завершення роботи GRACE-FO | розрив ряду після 2028 р. | GFZ [забезпечує керування місією до грудня 2029 р.](https://cpaess.ucar.edu/sites/default/files/grace-fo-2025-presentation/landerer-felix.pdf); [GRACE-C планують запустити в грудні 2028 р. з перекриттям щонайменше 6 місяців](https://www.gfz.de/en/grace-c) |

## 10. Список джерел

**Наукові праці**

1. Лук'янченко Ю. О. (2016). Застосування супутникових та наземних даних для побудови моделей гравітаційного поля Землі : автореф. дис. … канд. техн. наук : 05.24.01. Львів : НУ «Львівська політехніка». [Посилання](https://lpnu.ua/sites/default/files/2020/dissertation/1620/areflukianchenko1.pdf)
2. Марченко О. М., Ярема Н. П. (2008). Залежні від часу компоненти тензора інерції Землі за даними супутника GRACE. Геодезія, картографія і аерофотознімання, вип. 70. [Посилання](https://sciencetst.lpnu.ua/sites/default/files/journal-paper/2017/may/1745/gka70200801.pdf)
3. Lukianchenko, Iu., Gumennyi, M., Lopushanskyi, O., Semchenko, K., Spivak, V., & Matvyeyev, Ya. (2025). Construction of geoid and quasi-geoid height maps and their comparison on the territory of Europe. Ukrainian Journal of Applied Economics and Technology, 2025(3), 160–165. https://doi.org/10.36887/2415-8453-2025-3-31
4. Lukianchenko, Iu., Lopushanskyi, O., Gumennyi, M., & Chaikivska, S. (2025). \[Оцінка змін аномалій сили тяжіння і висот під час можливого переходу від УСК-2000 до GRS80; точну назву звірити\]. GeoTerrace-2025 Conference Proceedings, 1–5. https://doi.org/10.3997/2214-4609.202552035
5. Forostyna, M., Dzhuman, B., & Doskich, S. (2026). Hydrological loading in GNSS vertical displacement time series: An amplitude–phase analysis in western part of Ukraine. GeoTerrace-2026 Conference Proceedings. https://doi.org/10.3997/2214-4609.202659084
6. Bäthge, A., Ruz Vargas, C., Lischeid, G., et al. (2026). A global-scale time series dataset for groundwater studies within the Earth system. Scientific Data, 13, 401. https://doi.org/10.1038/s41597-026-06966-1
7. Davis, J. L., Elósegui, P., Mitrovica, J. X., & Tamisiea, M. E. (2004). Climate-driven deformation of the solid Earth from GRACE and GPS. Geophysical Research Letters, 31, L24605.
8. Farrell, W. E. (1972). Deformation of the Earth by surface loads. Reviews of Geophysics, 10(3), 761–797.
9. Gomez, M., Aguilera, H., Koch, J., et al. (2026). Analysis-ready European Groundwater Monitoring (EUGM) database. Earth System Science Data Discussions, препринт essd-2026-748. [Посилання](https://essd.copernicus.org/preprints/essd-2026-748/essd-2026-748.pdf)
10. Huscroft, J., Gleeson, T., Hartmann, J., & Börker, J. (2018). Compiling and mapping global permeability of the unconsolidated and consolidated Earth: GLobal HYdrogeology MaPS 2.0 (GLHYMPS 2.0). Geophysical Research Letters, 45. https://doi.org/10.1002/2017GL075860
11. Jekeli, C. (1981). Alternative methods to smooth the Earth's gravity field. Report No. 327, Department of Geodetic Science and Surveying, Ohio State University.
12. Klos, A., Kusche, J., Springer, A., et al. (2026). Dataset of daily vertical displacements observed by GPS between 1994 and 2023 for hydrogeodetic studies over Europe. Earth System Science Data, 18, 9057–9077. https://doi.org/10.5194/essd-18-9057-2026
13. Kusche, J., Schmidt, R., Petrovic, S., & Rietbroek, R. (2009). Decorrelated GRACE time-variable gravity solutions by GFZ, and their validation using a hydrological model. Journal of Geodesy, 83, 903–913.
14. Landerer, F. W., & Swenson, S. C. (2012). Accuracy of scaled GRACE terrestrial water storage estimates. Water Resources Research, 48, W04531. [Посилання](https://grace.jpl.nasa.gov/system/downloadable_items/3_Landerer.2011WR011453.pdf)
15. Landerer, F. W., Flechtner, F. M., Save, H., et al. (2020). Extending the global mass change data record: GRACE Follow-On instrument and science data performance. Geophysical Research Letters, 47, e2020GL088306.
16. Loomis, B. D., Rachlin, K. E., Wiese, D. N., Landerer, F. W., & Luthcke, S. B. (2020). Replacing GRACE/GRACE-FO C30 with satellite laser ranging: Impacts on Antarctic Ice Sheet mass change. Geophysical Research Letters, 47, e2019GL085488.
17. Peltier, W. R., Argus, D. F., & Drummond, R. (2018). Comment on "An assessment of the ICE-6G\_C (VM5a) glacial isostatic adjustment model" by Purcell et al. Journal of Geophysical Research: Solid Earth, 123, 2019–2028.
18. Rodell, M., Houser, P. R., Jambor, U., et al. (2004). The Global Land Data Assimilation System. Bulletin of the American Meteorological Society, 85(3), 381–394.
19. Rodell, M., Velicogna, I., & Famiglietti, J. S. (2009). Satellite-based estimates of groundwater depletion in India. Nature, 460, 999–1002.
20. Save, H., Bettadpur, S., & Tapley, B. D. (2016). High-resolution CSR GRACE RL05 mascons. Journal of Geophysical Research: Solid Earth, 121, 7547–7569.
21. Śliwińska-Bronowicz, J., et al. (2025). Temporal and spatial variability of groundwater storage derived from downscaled GRACE data in the transboundary Bug River Basin (Poland–Ukraine–Belarus border region). Science of the Total Environment, 1009, 181023. [Посилання](https://www-app2.gfz.de/grace-references/b2hd-2025ScTEn100981023S.html)
22. Solovey, T., Śliwińska-Bronowicz, J., Janica, R., Brzezińska, A., & Stradczuk, A. (2025). Fusing GRACE data into terrestrial water budgets to improve their predictive performance: a case study of the Bug River Transboundary Catchment, Polish-Ukrainian-Belarusian borderland. Geological Quarterly, 69, 16. https://doi.org/10.7306/gq.1789
23. Solovey, T., Śliwińska-Bronowicz, J., Janica, R., & Brzezińska, A. (2024). Terrestrial water storage changes in the Bug river transboundary catchment observed by GRACE and water balance analysis. [Посилання](https://par.nsf.gov/biblio/10577738)
24. Sun, Y., Riva, R., & Ditmar, P. (2016). Optimizing estimates of annual variations and trends in geocenter motion and J2 from a combination of GRACE data and geophysical models. Journal of Geophysical Research: Solid Earth, 121, 8352–8370.
25. Swenson, S., & Wahr, J. (2006). Post-processing removal of correlated errors in GRACE data. Geophysical Research Letters, 33, L08402.
26. van Dam, T., Wahr, J., & Lavallée, D. (2007). A comparison of annual vertical crustal displacements from GPS and Gravity Recovery and Climate Experiment (GRACE) over Europe. Journal of Geophysical Research, 112, B03404.
27. Vishwakarma, B. D., Devaraju, B., & Sneeuw, N. (2018). What is the spatial resolution of GRACE satellite products for hydrology? Remote Sensing, 10(6), 852. https://doi.org/10.3390/rs10060852
28. Wahr, J., Molenaar, M., & Bryan, F. (1998). Time variability of the Earth's gravity field: Hydrological and oceanic effects and their possible detection using GRACE. Journal of Geophysical Research, 103(B12), 30205–30229.
29. Watkins, M. M., Wiese, D. N., Yuan, D.-N., Boening, C., & Landerer, F. W. (2015). Improved methods for observing Earth's time variable mass distribution with GRACE using spherical cap mascons. Journal of Geophysical Research: Solid Earth, 120, 2648–2671.
30. Wessel, P., Luis, J. F., Uieda, L., Scharroo, R., Wobbe, F., Smith, W. H. F., & Tian, D. (2019). The Generic Mapping Tools Version 6. Geochemistry, Geophysics, Geosystems, 20(11), 5556–5564. https://doi.org/10.1029/2019GC008515
31. Yi, S., Li, H., Han, S.-C., Sneeuw, N., Yuan, C., Song, C., Yeo, I.-Y., & McCullough, C. M. (2025). Quantification of the flood discharge following the 2023 Kakhovka Dam breach using satellite remote sensing. Water Resources Research, 61(3), e2024WR038314. https://doi.org/10.1029/2024WR038314
32. Hohensinn, R., et al. (2026). Continental water storage trends and budgets from the GRACE/GRACE-FO Global Gravity-based Groundwater Product (G3P). EGUsphere, препринт. [Посилання](https://egusphere.copernicus.org/preprints/2026/egusphere-2026-975/egusphere-2026-975-manuscript-version3.pdf)

**Дані, програми та стан місій**

- [GRACE-FO Level-2 CSR RL06.3 (PO.DAAC)](https://podaac.jpl.nasa.gov/dataset/GRACEFO_L2_CSR_MONTHLY_0063)
- [Маскони JPL RL06.3Mv04 (PO.DAAC)](https://podaac.jpl.nasa.gov/dataset/TELLUS_GRAC-GRFO_MASCON_GRID_RL06.3_V4)
- [Маскони CSR RL06.3](https://www2.csr.utexas.edu/grace/RL06_mascons.html)
- [Примітки до релізу GFZ RL06.3, TN-13, TN-14](https://isdcftp-ng.gfz.de/grace-fo/DOCUMENTS/RELEASE_NOTES/GRACE-FO_GFZ_L2_Release_Notes_for_RL06.3.pdf)
- [Документація GRACE-FO (PO.DAAC)](https://podaac.jpl.nasa.gov/gravity/gracefo-documentation)
- [G3P, глобальний продукт підземних вод](https://doi.org/10.5880/G3P.2023.001)
- [EUGM — дані на Zenodo](https://doi.org/10.5281/zenodo.21891416); [GROW](https://openscience.ub.uni-mainz.de/handle/20.500.12030/15987); [IGRAC GGIS і GGMN](https://ggis.un-igrac.org/view/tba/)
- [Зміщення ГНСС для гідрогеодезії (Klos et al., 2026)](https://doi.org/10.18150/68WQXO); щодобові координати ГНСС — Nevada Geodetic Laboratory
- [DAHITI (DGFI-TUM)](https://dahiti.dgfi.tum.de)
- [GLHYMPS 2.0](https://dx.doi.org/10.5683/sp2/dlgxyo)
- [Стан GRACE-FO, презентація Landerer, GSTM 2025](https://cpaess.ucar.edu/sites/default/files/grace-fo-2025-presentation/landerer-felix.pdf)
- [GRACE-C (GFZ)](https://www.gfz.de/en/grace-c); [стан реалізації GRACE-C, GSTM 2026](https://meetingorganizer.copernicus.org/GSTM2026/GSTM2026-88.html)
- [GMT 6.7 — список змін](https://docs.generic-mapping-tools.org/6.7/changes.html); [новини GMT і PyGMT](https://forum.generic-mapping-tools.org/c/news/8)
- [NetCDF-Java (Unidata)](https://www.unidata.ucar.edu/taxonomy/term/4); [Orekit — історія версій](https://www.orekit.org/static/changes.html)
- [gravity-toolkit](https://gravity-toolkit.readthedocs.io/en/stable/)
- [Моніторинг вод у 2026 р.: 587 пунктів підземних вод](https://www.me.gov.ua/News/Print/7da0572e-8c2a-47db-99ac-0cc9465b7de8?lang=uk-UA)
