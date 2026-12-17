package com.example.icons

/**
 * Extensible multilingual semantic dictionary mapping activity concepts across
 * Persian keywords, English keywords, synonyms, semantic groups, and candidate icon concepts.
 */
object SemanticDictionary {

    val entries: List<SemanticConceptEntry> = listOf(
        SemanticConceptEntry(
            id = "reading_study",
            canonicalLabel = "Reading & Study",
            persianKeywords = listOf(
                "مطالعه", "کتاب", "خواندن", "کتابخوانی", "درس", "آموزش", "یادگیری",
                "تحصیل", "دانشگاه", "مدرسه", "جزوه", "یادداشت", "کتابخانه", "نوشتن",
                "تحقیق", "مقاله", "زبان", "انگلیسی"
            ),
            englishKeywords = listOf(
                "reading", "read", "book", "books", "study", "studying", "education",
                "learning", "learn", "library", "notebook", "notes", "pencil", "writing",
                "language", "literature", "exam", "homework", "research"
            ),
            synonyms = listOf("reading", "book", "education", "learning", "library", "study", "notebook", "writing"),
            semanticGroups = listOf("Reading", "Books", "Learning", "Education", "Knowledge", "Writing"),
            candidateConcepts = listOf(
                CandidateConceptSpec("book", "Book", listOf("book", "reading"), "lucide:book", "book", 1.00),
                CandidateConceptSpec("open-book", "Open Book", listOf("book-open", "open-book"), "lucide:book-open", "book", 0.98),
                CandidateConceptSpec("education", "Education", listOf("graduation-cap", "education"), "lucide:graduation-cap", "book", 0.95),
                CandidateConceptSpec("notebook", "Notebook", listOf("notebook", "notebook-pen"), "lucide:notebook", "book", 0.92),
                CandidateConceptSpec("library", "Library", listOf("library", "books"), "lucide:library", "book", 0.90),
                CandidateConceptSpec("pencil", "Pencil", listOf("pencil", "pen-line"), "lucide:pencil", "book", 0.88)
            )
        ),
        SemanticConceptEntry(
            id = "fitness_workout",
            canonicalLabel = "Fitness & Workout",
            persianKeywords = listOf(
                "ورزش", "بدنسازی", "باشگاه", "تمرین", "فیتنس", "تناسب اندام", "وزنه",
                "دمبل", "حرکت", "ایروبیک", "کشش", "نرمش", "تندرستی", "سلامتی"
            ),
            englishKeywords = listOf(
                "workout", "fitness", "gym", "exercise", "training", "strength",
                "weightlifting", "weights", "dumbbell", "muscle", "crossfit", "cardio", "sport"
            ),
            synonyms = listOf("fitness", "exercise", "gym", "workout", "strength", "health"),
            semanticGroups = listOf("Fitness", "Exercise", "Running", "Gym", "Health", "Strength training"),
            candidateConcepts = listOf(
                CandidateConceptSpec("dumbbell", "Dumbbell", listOf("dumbbell"), "lucide:dumbbell", "dumbbell", 1.00),
                CandidateConceptSpec("running", "Running", listOf("run", "running"), "tabler:run", "dumbbell", 0.96),
                CandidateConceptSpec("heart-pulse", "Heart Pulse", listOf("heart-pulse", "pulse"), "lucide:heart-pulse", "dumbbell", 0.94),
                CandidateConceptSpec("sneakers", "Sneakers", listOf("shoe", "sneakers"), "tabler:shoe", "dumbbell", 0.91),
                CandidateConceptSpec("fitness", "Fitness", listOf("activity", "fitness"), "lucide:activity", "dumbbell", 0.89),
                CandidateConceptSpec("weightlifting", "Weightlifting", listOf("barbell", "weightlifting"), "tabler:barbell", "dumbbell", 0.87)
            )
        ),
        SemanticConceptEntry(
            id = "running_cardio",
            canonicalLabel = "Running & Cardio",
            persianKeywords = listOf(
                "دویدن", "دو", "جاگینگ", "ماراتن", "پیاده روی", "قدم زدن", "پیاده"
            ),
            englishKeywords = listOf(
                "running", "run", "jog", "jogging", "sprint", "marathon", "cardio",
                "track", "footprints", "walking", "walk", "sneakers"
            ),
            synonyms = listOf("running", "jogging", "sprint", "cardio", "track", "walking"),
            semanticGroups = listOf("Running", "Cardio", "Fitness", "Steps", "Outdoor"),
            candidateConcepts = listOf(
                CandidateConceptSpec("running", "Running", listOf("run", "running"), "tabler:run", "dumbbell", 1.00),
                CandidateConceptSpec("sneakers", "Sneakers", listOf("shoe", "sneakers"), "tabler:shoe", "dumbbell", 0.96),
                CandidateConceptSpec("footprints", "Footprints", listOf("footprints"), "lucide:footprints", "dumbbell", 0.94),
                CandidateConceptSpec("fitness", "Fitness", listOf("activity", "fitness"), "lucide:activity", "dumbbell", 0.91),
                CandidateConceptSpec("heart-pulse", "Heart Pulse", listOf("heart-pulse"), "lucide:heart-pulse", "dumbbell", 0.89)
            )
        ),
        SemanticConceptEntry(
            id = "home_living",
            canonicalLabel = "Home & Living",
            persianKeywords = listOf(
                "خانه", "منزل", "خونه", "اتاق", "مبل", "استراحت در خانه", "تمیزکاری",
                "نظافت", "خانواده", "چیدمان", "آپارتمان", "زندگی"
            ),
            englishKeywords = listOf(
                "home", "house", "room", "living", "sofa", "couch", "apartment",
                "family", "domestic", "cleaning", "chore", "chores", "lamp", "furniture"
            ),
            synonyms = listOf("home", "house", "living", "domestic", "family", "furniture"),
            semanticGroups = listOf("Home", "Living Room", "Family", "Rest", "Cleaning"),
            candidateConcepts = listOf(
                CandidateConceptSpec("home", "Home", listOf("home", "house"), "lucide:home", "sleep", 1.00),
                CandidateConceptSpec("sofa", "Sofa", listOf("sofa", "couch"), "lucide:sofa", "sleep", 0.95),
                CandidateConceptSpec("bed", "Bed", listOf("bed", "bedroom"), "lucide:bed", "sleep", 0.92),
                CandidateConceptSpec("lamp", "Lamp", listOf("lamp", "light"), "lucide:lamp", "sleep", 0.90),
                CandidateConceptSpec("cleaning", "Cleaning", listOf("broom", "cleaning", "sparkles"), "tabler:broom", "sleep", 0.88),
                CandidateConceptSpec("family", "Family", listOf("users", "family"), "lucide:users", "sleep", 0.86)
            )
        ),
        SemanticConceptEntry(
            id = "coffee_cafe",
            canonicalLabel = "Coffee & Beverages",
            persianKeywords = listOf(
                "قهوه", "قهوه خوردن", "اسپرسو", "لاته", "کاپوچینو", "کافه", "نوشیدنی",
                "نوشیدنی گرم", "چای", "دمنوش", "فنجان", "ماگ", "کافئین"
            ),
            englishKeywords = listOf(
                "coffee", "espresso", "latte", "cappuccino", "cafe", "cafeteria", "mug",
                "cup", "tea", "caffeine", "beverage", "drink", "barista", "morning coffee"
            ),
            synonyms = listOf("coffee", "espresso", "cafe", "mug", "cup", "beverage", "tea"),
            semanticGroups = listOf("Coffee", "Cafe", "Beverages", "Cup", "Morning routine"),
            candidateConcepts = listOf(
                CandidateConceptSpec("coffee", "Coffee", listOf("coffee"), "lucide:coffee", "coffee", 1.00),
                CandidateConceptSpec("mug", "Mug", listOf("mug", "coffee-mug"), "tabler:mug", "coffee", 0.95),
                CandidateConceptSpec("cup", "Cup", listOf("cup-soda", "cup"), "lucide:cup-soda", "coffee", 0.92),
                CandidateConceptSpec("cafe", "Cafe", listOf("store", "cafe"), "lucide:store", "coffee", 0.89),
                CandidateConceptSpec("hot-beverage", "Hot Beverage", listOf("tea", "teapot", "hot-beverage"), "tabler:teapot", "coffee", 0.86)
            )
        ),
        SemanticConceptEntry(
            id = "coding_dev",
            canonicalLabel = "Coding & Programming",
            persianKeywords = listOf(
                "برنامه نویسی", "کد", "کدنویسی", "توسعه نرم افزار", "نرم افزار",
                "کامپیوتر", "لپ تاپ", "دیباگ", "دیتابیس", "پایگاه داده", "ترمینال",
                "مهندسی", "وب", "اپلیکیشن", "هوش مصنوعی"
            ),
            englishKeywords = listOf(
                "coding", "code", "programming", "program", "developer", "development",
                "software", "laptop", "terminal", "console", "bug", "debug", "database",
                "keyboard", "backend", "frontend", "deep work", "tech"
            ),
            synonyms = listOf("code", "programming", "software", "developer", "engineering", "tech"),
            semanticGroups = listOf("Programming", "Software", "Terminal", "Developer", "Computer"),
            candidateConcepts = listOf(
                CandidateConceptSpec("code", "Code", listOf("code", "code-2"), "lucide:code", "code", 1.00),
                CandidateConceptSpec("laptop", "Laptop", listOf("laptop", "computer"), "lucide:laptop", "code", 0.96),
                CandidateConceptSpec("terminal", "Terminal", listOf("terminal", "console"), "lucide:terminal", "code", 0.94),
                CandidateConceptSpec("bug", "Bug", listOf("bug", "debug"), "lucide:bug", "code", 0.91),
                CandidateConceptSpec("database", "Database", listOf("database", "server"), "lucide:database", "code", 0.89),
                CandidateConceptSpec("keyboard", "Keyboard", listOf("keyboard"), "lucide:keyboard", "code", 0.87)
            )
        ),
        SemanticConceptEntry(
            id = "sleep_rest",
            canonicalLabel = "Sleep & Rest",
            persianKeywords = listOf(
                "خواب", "خوابیدن", "چرت", "استراحت", "شب", "تخت", "بیدار شدن", "سحر"
            ),
            englishKeywords = listOf(
                "sleep", "sleeping", "nap", "rest", "bedtime", "bed", "night", "dream", "alarm"
            ),
            synonyms = listOf("sleep", "nap", "rest", "bedtime", "night"),
            semanticGroups = listOf("Sleep", "Night", "Rest", "Recovery"),
            candidateConcepts = listOf(
                CandidateConceptSpec("bed", "Bed", listOf("bed"), "lucide:bed", "sleep", 1.00),
                CandidateConceptSpec("moon", "Moon", listOf("moon", "night"), "lucide:moon", "sleep", 0.96),
                CandidateConceptSpec("alarm-clock", "Alarm Clock", listOf("alarm-clock"), "lucide:alarm-clock", "sleep", 0.90),
                CandidateConceptSpec("cloud", "Dream", listOf("cloud", "cloud-moon"), "lucide:cloud-moon", "sleep", 0.86)
            )
        ),
        SemanticConceptEntry(
            id = "food_cooking",
            canonicalLabel = "Food & Meals",
            persianKeywords = listOf(
                "غذا", "ناهار", "شام", "صبحانه", "آشپزی", "خوردن", "میوه", "سبزیجات",
                "رستوران", "تغذیه", "پخت", "سالاد", "میان وعده"
            ),
            englishKeywords = listOf(
                "food", "meal", "lunch", "dinner", "breakfast", "cooking", "cook",
                "eat", "eating", "kitchen", "fruit", "apple", "salad", "nutrition", "chef"
            ),
            synonyms = listOf("meal", "dining", "cooking", "nutrition", "food"),
            semanticGroups = listOf("Food", "Meals", "Cooking", "Nutrition"),
            candidateConcepts = listOf(
                CandidateConceptSpec("utensils", "Utensils", listOf("utensils", "dining"), "lucide:utensils", "utensils", 1.00),
                CandidateConceptSpec("chef-hat", "Cooking", listOf("chef-hat", "cooking"), "lucide:chef-hat", "utensils", 0.95),
                CandidateConceptSpec("apple", "Fruit", listOf("apple", "fruit"), "lucide:apple", "utensils", 0.92),
                CandidateConceptSpec("salad", "Salad", listOf("salad", "carrot"), "lucide:carrot", "utensils", 0.89),
                CandidateConceptSpec("flame", "Stove", listOf("flame"), "lucide:flame", "utensils", 0.85)
            )
        ),
        SemanticConceptEntry(
            id = "music_audio",
            canonicalLabel = "Music & Audio",
            persianKeywords = listOf(
                "موسیقی", "موزیک", "آهنگ", "گوش دادن", "پادکست", "نواختن", "ساز",
                "گیتار", "پیانو", "خوانندگی", "صدا", "هدفون"
            ),
            englishKeywords = listOf(
                "music", "song", "songs", "audio", "podcast", "headphones", "listen",
                "listening", "guitar", "piano", "instrument", "playlist", "sound"
            ),
            synonyms = listOf("music", "audio", "podcast", "sound", "instrument"),
            semanticGroups = listOf("Music", "Audio", "Podcast", "Relaxation"),
            candidateConcepts = listOf(
                CandidateConceptSpec("music", "Music", listOf("music"), "lucide:music", "music", 1.00),
                CandidateConceptSpec("headphones", "Headphones", listOf("headphones"), "lucide:headphones", "music", 0.96),
                CandidateConceptSpec("guitar", "Guitar", listOf("guitar"), "lucide:guitar", "music", 0.91),
                CandidateConceptSpec("mic", "Podcast", listOf("mic", "microphone"), "lucide:mic", "music", 0.88),
                CandidateConceptSpec("radio", "Radio", listOf("radio"), "lucide:radio", "music", 0.85)
            )
        ),
        SemanticConceptEntry(
            id = "gaming_leisure",
            canonicalLabel = "Gaming & Leisure",
            persianKeywords = listOf(
                "بازی", "گیم", "سرگرمی", "فیلم", "سینما", "تفریح", "پلی استیشن"
            ),
            englishKeywords = listOf(
                "gaming", "game", "games", "play", "playing", "gamepad", "joystick",
                "movie", "movies", "cinema", "fun", "leisure", "entertainment"
            ),
            synonyms = listOf("gaming", "game", "leisure", "entertainment", "play"),
            semanticGroups = listOf("Gaming", "Entertainment", "Leisure"),
            candidateConcepts = listOf(
                CandidateConceptSpec("gamepad", "Gamepad", listOf("gamepad-2", "gamepad"), "lucide:gamepad-2", "gamepad", 1.00),
                CandidateConceptSpec("trophy", "Trophy", listOf("trophy"), "lucide:trophy", "gamepad", 0.93),
                CandidateConceptSpec("tv", "Cinema", listOf("tv", "film"), "lucide:film", "gamepad", 0.89),
                CandidateConceptSpec("sparkles", "Fun", listOf("sparkles"), "lucide:sparkles", "gamepad", 0.85)
            )
        ),
        SemanticConceptEntry(
            id = "work_meetings",
            canonicalLabel = "Work & Meetings",
            persianKeywords = listOf(
                "کار", "جلسه", "اداره", "شرکت", "پروژه", "ایمیل", "تماس", "برنامه ریزی",
                "مدیریت", "گزارش", "فروش", "دفتر"
            ),
            englishKeywords = listOf(
                "work", "job", "office", "meeting", "meetings", "project", "task", "email",
                "call", "planning", "schedule", "calendar", "briefcase", "business"
            ),
            synonyms = listOf("work", "office", "business", "meeting", "productivity"),
            semanticGroups = listOf("Work", "Productivity", "Office", "Meetings"),
            candidateConcepts = listOf(
                CandidateConceptSpec("briefcase", "Briefcase", listOf("briefcase", "work"), "lucide:briefcase", "code", 1.00),
                CandidateConceptSpec("calendar", "Calendar", listOf("calendar"), "lucide:calendar", "code", 0.95),
                CandidateConceptSpec("users", "Meeting", listOf("users"), "lucide:users", "code", 0.92),
                CandidateConceptSpec("mail", "Email", listOf("mail"), "lucide:mail", "code", 0.89),
                CandidateConceptSpec("clock", "Schedule", listOf("clock"), "lucide:clock", "code", 0.86)
            )
        ),
        SemanticConceptEntry(
            id = "mindfulness_health",
            canonicalLabel = "Mindfulness & Health",
            persianKeywords = listOf(
                "مدیتیشن", "یوگا", "آرامش", "تنفس", "دعا", "نیایش", "مراقبه",
                "دارو", "پزشک", "دکتر", "آب", "آبرسانی", "دوش", "حمام"
            ),
            englishKeywords = listOf(
                "meditation", "meditate", "yoga", "mindfulness", "calm", "breathe", "pray",
                "health", "medicine", "pill", "doctor", "water", "hydration", "shower"
            ),
            synonyms = listOf("meditation", "mindfulness", "calm", "health", "wellness"),
            semanticGroups = listOf("Mindfulness", "Health", "Wellness", "Calm"),
            candidateConcepts = listOf(
                CandidateConceptSpec("brain", "Mindfulness", listOf("brain"), "lucide:brain", "sleep", 0.96),
                CandidateConceptSpec("heart-pulse", "Health", listOf("heart-pulse", "heart"), "lucide:heart-pulse", "dumbbell", 0.95),
                CandidateConceptSpec("droplet", "Hydration", listOf("droplet", "water"), "lucide:droplet", "coffee", 0.92),
                CandidateConceptSpec("pill", "Medicine", listOf("pill"), "lucide:pill", "sleep", 0.89),
                CandidateConceptSpec("sun", "Calm", listOf("sun", "sparkles"), "lucide:sun", "sleep", 0.86)
            )
        ),
        SemanticConceptEntry(
            id = "shopping_finance",
            canonicalLabel = "Shopping & Finance",
            persianKeywords = listOf(
                "خرید", "فروشگاه", "بازار", "سوپرمارکت", "بانک", "حساب", "پول", "بودجه", "هزینه"
            ),
            englishKeywords = listOf(
                "shopping", "shop", "store", "groceries", "grocery", "market", "buy",
                "finance", "budget", "bank", "money", "wallet", "payment"
            ),
            synonyms = listOf("shopping", "groceries", "finance", "budget", "wallet"),
            semanticGroups = listOf("Shopping", "Finance", "Errands"),
            candidateConcepts = listOf(
                CandidateConceptSpec("shopping-cart", "Shopping", listOf("shopping-cart", "shopping-bag"), "lucide:shopping-cart", "utensils", 1.00),
                CandidateConceptSpec("wallet", "Wallet", listOf("wallet", "banknote"), "lucide:wallet", "code", 0.94),
                CandidateConceptSpec("store", "Store", listOf("store"), "lucide:store", "utensils", 0.89)
            )
        ),
        SemanticConceptEntry(
            id = "travel_commute",
            canonicalLabel = "Travel & Commute",
            persianKeywords = listOf(
                "سفر", "مسافرت", "رانندگی", "ماشین", "مترو", "اتوبوس", "دوچرخه",
                "هواپیما", "رفت و آمد", "طبیعت", "پارک", "کوهنوردی"
            ),
            englishKeywords = listOf(
                "travel", "trip", "drive", "driving", "car", "commute", "bike", "cycling",
                "bicycle", "plane", "flight", "train", "nature", "park", "hiking", "outdoor"
            ),
            synonyms = listOf("travel", "commute", "cycling", "driving", "outdoor"),
            semanticGroups = listOf("Travel", "Commute", "Outdoor"),
            candidateConcepts = listOf(
                CandidateConceptSpec("car", "Car", listOf("car"), "lucide:car", "code", 0.96),
                CandidateConceptSpec("bike", "Cycling", listOf("bike"), "lucide:bike", "dumbbell", 0.95),
                CandidateConceptSpec("plane", "Travel", listOf("plane"), "lucide:plane", "code", 0.93),
                CandidateConceptSpec("trees", "Nature", listOf("trees", "compass"), "lucide:trees", "dumbbell", 0.90)
            )
        ),
        SemanticConceptEntry(
            id = "art_creativity",
            canonicalLabel = "Art & Photography",
            persianKeywords = listOf(
                "نقاشی", "طراحی", "هنر", "عکاسی", "دوربین", "رنگ", "خلاقیت", "باغبانی", "گل"
            ),
            englishKeywords = listOf(
                "art", "painting", "paint", "drawing", "draw", "sketch", "design",
                "photography", "photo", "camera", "creative", "gardening", "plants"
            ),
            synonyms = listOf("art", "design", "sketch", "photography", "creativity"),
            semanticGroups = listOf("Art", "Creativity", "Photography", "Garden"),
            candidateConcepts = listOf(
                CandidateConceptSpec("palette", "Art", listOf("palette", "brush"), "lucide:palette", "book", 0.98),
                CandidateConceptSpec("camera", "Camera", listOf("camera"), "lucide:camera", "book", 0.95),
                CandidateConceptSpec("pencil", "Sketch", listOf("pencil", "pen-tool"), "lucide:pencil", "book", 0.92),
                CandidateConceptSpec("flower", "Garden", listOf("flower-2", "sprout"), "lucide:sprout", "utensils", 0.88)
            )
        )
    )
}
