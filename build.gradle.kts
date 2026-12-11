plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.28" apply false
}

// Los archivos de compilación van FUERA de la carpeta del proyecto (C:\Users\<vos>\.gradle-builds\...).
// Así OneDrive / antivirus no bloquean los archivos temporales y evitamos el error "Unable to delete directory".
subprojects {
    if (System.getenv("CI") == null) {
        layout.buildDirectory.set(File(System.getProperty("user.home"), ".gradle-builds/BibliotecaYT/${project.name}"))
    }
}
