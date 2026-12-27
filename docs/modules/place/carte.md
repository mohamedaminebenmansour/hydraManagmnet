# The map without overload (T274, T275, D339)

| Rule | |
|---|---|
| **CA1** Layers | Avancement, Problèmes, Photos, À préparer, Messages. A layer has its number beside its name. The choice stays on this device |
| **CA2** What is open the first time | Avancement, Problèmes, À préparer. Photos and messages are closed when there are more than 40 of them |
| **CA3** Near points are one | Under 44 pixels (a finger), with their number. The colour is the worst inside: red, orange, blue. A touch goes nearer; at the closest view, or when they are at the same place, it opens their list |
| **CA4** The server sets the limit | 60 days, 200 photos, 200 messages, and it says how many are left out. The browser draws what is in the window |
| **CA5** The map is never the only way | Each thing on it is also in a list: strips, « Problèmes », messages. A person who does not see colours, or uses the keyboard, loses nothing |
| **CA6** A line is drawn once | The plan in grey, what is seen of the step chosen in blue, measured in green, hole in orange dots, difficult place as a sign |
| **CA7** The control tower | « Ce soir », « Carte »: one sign for each chantier. Red = something stops or waits, grey = no news today, blue = news. A touch opens its card; from there, the message on its map |
| **CA8** Nobody is followed | A sign is a chantier, a photo, a problem. Never a person |
| **CA9** A message may be a voice | [`voix-carte.md`](voix-carte.md). The list says « voix écoutée » or « pas encore écoutée » |

**What we did not take**: heat maps (they hide the number), animation, 3D, a library of maps. 200 points need none of them. If one day a chantier has more than 2,000 points in one window, the choice is made again (MapLibre, licence BSD, to check).
